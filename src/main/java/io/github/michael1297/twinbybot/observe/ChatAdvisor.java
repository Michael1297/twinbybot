package io.github.michael1297.twinbybot.observe;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import io.github.michael1297.twinbybot.ai.AiClient;
import io.github.michael1297.twinbybot.ai.ChatReader;
import io.github.michael1297.twinbybot.ai.ConversationAgent;
import io.github.michael1297.twinbybot.chat.ChatMessage;
import io.github.michael1297.twinbybot.chat.ChatMessageRepository;
import io.github.michael1297.twinbybot.chat.ChatScreenParser;
import io.github.michael1297.twinbybot.chat.Conversation;
import io.github.michael1297.twinbybot.chat.ConversationRepository;
import io.github.michael1297.twinbybot.chat.Draft;
import io.github.michael1297.twinbybot.chat.DraftRepository;
import io.github.michael1297.twinbybot.config.BotProperties;
import io.github.michael1297.twinbybot.device.DeviceAction;
import io.github.michael1297.twinbybot.notify.Notifier;
import io.github.michael1297.twinbybot.profile.Decision;
import io.github.michael1297.twinbybot.profile.DecisionRepository;
import io.github.michael1297.twinbybot.profile.Profile;
import io.github.michael1297.twinbybot.profile.ProfileRepository;
import io.github.michael1297.twinbybot.profile.Verdict;
import io.github.michael1297.twinbybot.screen.Screen;

/**
 * Match and chat screens: keeps the message history and suggests the next message.
 * Never sends: the person pastes the draft and taps send.
 */
@Component
public class ChatAdvisor {

    private static final Logger log = LoggerFactory.getLogger(ChatAdvisor.class);
    private static final int RECENT_LIKES_FOR_MATCH = 50;

    private final ChatScreenParser parser;
    private final ConversationRepository conversations;
    private final ChatMessageRepository messages;
    private final DraftRepository drafts;
    private final ProfileRepository profiles;
    private final DecisionRepository decisions;
    private final ConversationAgent agent;
    private final ChatReader chatReader;
    private final Notifier notifier;
    private final BotProperties.Conversation props;
    private final Clock clock;

    public ChatAdvisor(ChatScreenParser parser, ConversationRepository conversations, ChatMessageRepository messages,
            DraftRepository drafts, ProfileRepository profiles, DecisionRepository decisions, ConversationAgent agent,
            ChatReader chatReader, Notifier notifier, BotProperties properties, Clock clock) {
        this.chatReader = chatReader;
        this.parser = parser;
        this.conversations = conversations;
        this.messages = messages;
        this.drafts = drafts;
        this.profiles = profiles;
        this.decisions = decisions;
        this.agent = agent;
        this.notifier = notifier;
        this.props = properties.conversation();
        this.clock = clock;
    }

    /** "New match" sheet: the match is almost always the profile liked last, or one whose name is on screen. */
    public List<DeviceAction> onMatch(Screen screen) {
        List<Decision> recent = decisions.findRecent(PageRequest.of(0, RECENT_LIKES_FOR_MATCH)).stream()
                .filter(d -> d.getVerdict() == Verdict.LIKE)
                .toList();
        Optional<Profile> matched = recent.stream()
                .map(Decision::getProfile)
                .filter(p -> screen.lines().stream().anyMatch(line -> line.contains(p.getName())))
                .findFirst()
                .or(() -> recent.stream().findFirst().map(Decision::getProfile));
        if (matched.isEmpty()) {
            return List.of(DeviceAction.notify("match:unknown", "Новая пара", "Профиль не найден в истории бота"));
        }

        Profile profile = matched.get();
        Conversation conversation = conversationFor(profile.getName());
        boolean firstTime = conversation.getMatchedAt() == null;
        conversation.markMatched(clock.instant());
        conversation.linkProfile(profile);
        conversation = conversations.save(conversation);
        if (firstTime) {
            notifier.send("Новая пара", profile.getName());
        }

        try {
            Optional<Draft> opener = drafts.findFirstByConversationAndReplyToIsNullOrderByIdDesc(conversation);
            Draft draft = opener.isPresent() ? opener.get() : createDraft(conversation, null, List.of());
            return toActions(conversation, draft, "Новая пара: ");
        } catch (AiClient.AiException e) {
            return aiUnavailable(conversation.getPeerName(), e);
        }
    }

    public List<DeviceAction> onChat(Screen screen) {
        try {
            return chat(screen);
        } catch (AiClient.AiException e) {
            return aiUnavailable("чат", e);
        }
    }

    private List<DeviceAction> chat(Screen screen) {
        Optional<ChatScreenParser.ChatScreen> parsed = parser.parse(screen);
        if (layoutRulesUnsure(parsed)) {
            // Layout rules failed or look wrong: let the model read the screen.
            try {
                Optional<ChatScreenParser.ChatScreen> byAi = chatReader.read(screen).map(ChatAdvisor::fromAi);
                if (byAi.isPresent()) {
                    parsed = byAi;
                }
            } catch (AiClient.AiException e) {
                if (parsed.isEmpty()) {
                    throw e;
                }
                log.warn("AI chat read failed, using the layout rules: {}", e.getMessage());
            }
        }
        if (parsed.isEmpty()) {
            log.info("Chat screen not understood, no draft");
            return List.of();
        }
        ChatScreenParser.ChatScreen chat = parsed.get();
        log.info("Chat with {}: {} messages, last from {}", chat.peerName(), chat.lines().size(),
                chat.lines().isEmpty() ? "nobody" : chat.lines().get(chat.lines().size() - 1).direction());
        Conversation conversation = conversationFor(chat.peerName());
        if (conversation.getProfile() == null) {
            profiles.findFirstByNameOrderByFirstSeenDesc(chat.peerName()).ifPresent(conversation::linkProfile);
        }
        conversation.touch(clock.instant());
        Conversation saved = conversations.save(conversation);

        ChatMessage last = null;
        for (ChatScreenParser.ChatLine line : chat.lines()) {
            last = messages.findByConversationAndDirectionAndText(saved, line.direction(), line.text())
                    .orElseGet(() -> messages.save(new ChatMessage(saved, line.direction(), line.text(),
                            clock.instant())));
        }
        conversation = saved;

        if (last == null) {
            Draft opener = drafts.findFirstByConversationAndReplyToIsNullOrderByIdDesc(saved)
                    .orElseGet(() -> createDraft(saved, null, List.of()));
            return toActions(saved, opener, "Первое сообщение: ");
        }
        if (last.getDirection() == ChatMessage.Direction.OUT) {
            // Our turn is done; wait for the match to answer.
            return List.of();
        }
        Optional<Draft> existing = drafts.findFirstByConversationAndReplyToOrderByIdDesc(conversation, last);
        Draft draft = existing.isPresent() ? existing.get() : createDraft(conversation, last, history(conversation));
        return toActions(conversation, draft, "Ответ: ");
    }

    /**
     * When to ask the model instead of trusting the layout rules: no chat found, a chat with no bubbles that is
     * not Twinby's "empty chat" screen, or every bubble taken as ours (which would leave the bot silent).
     */
    private static boolean layoutRulesUnsure(Optional<ChatScreenParser.ChatScreen> parsed) {
        if (parsed.isEmpty()) {
            return true;
        }
        List<ChatScreenParser.ChatLine> lines = parsed.get().lines();
        if (lines.isEmpty()) {
            return !parsed.get().empty();
        }
        return lines.stream().allMatch(l -> l.direction() == ChatMessage.Direction.OUT);
    }

    private static ChatScreenParser.ChatScreen fromAi(ChatReader.Answer answer) {
        List<ChatScreenParser.ChatLine> lines = (answer.messages() == null ? List.<ChatReader.Message>of()
                : answer.messages()).stream()
                .filter(m -> m.text() != null && !m.text().isBlank())
                .map(m -> new ChatScreenParser.ChatLine(
                        m.fromMe() ? ChatMessage.Direction.OUT : ChatMessage.Direction.IN, m.text().strip()))
                .toList();
        return new ChatScreenParser.ChatScreen(answer.peerName().strip(), lines, lines.isEmpty());
    }

    /** The phone shows why there is no draft, instead of silence (e.g. the provider is out of credits). */
    private static List<DeviceAction> aiUnavailable(String where, AiClient.AiException e) {
        log.warn("Drafting failed ({}): {}", where, e.getMessage());
        return List.of(DeviceAction.notify("ai-error:" + e.getMessage().hashCode(), "ИИ недоступен — черновика нет",
                e.getMessage()));
    }

    private Conversation conversationFor(String peerName) {
        return conversations.findByPeerName(peerName)
                .orElseGet(() -> new Conversation(peerName, clock.instant()));
    }

    private List<ChatMessage> history(Conversation conversation) {
        List<ChatMessage> latest = new ArrayList<>(
                messages.findLatest(conversation, PageRequest.of(0, props.historyLimit())));
        Collections.reverse(latest);
        return latest;
    }

    /** @throws AiClient.AiException when the model is unavailable; callers turn it into a notification */
    private Draft createDraft(Conversation conversation, ChatMessage replyTo, List<ChatMessage> history) {
        ConversationAgent.Suggestion suggestion =
                agent.draft(conversation.getPeerName(), conversation.getProfile(), history);
        if (suggestion.handoff()) {
            notifier.send("Нужен человек: " + conversation.getPeerName(), suggestion.handoffReason());
        }
        return drafts.save(new Draft(conversation, replyTo, suggestion.message(), suggestion.handoff(),
                suggestion.handoffReason(), clock.instant()));
    }

    private List<DeviceAction> toActions(Conversation conversation, Draft draft, String titlePrefix) {
        String ref = "draft:" + draft.getId();
        if (draft.isHandoff()) {
            // Not copied on purpose: this one the person should write themselves.
            String reason = draft.getHandoffReason() == null ? "" : draft.getHandoffReason();
            return List.of(DeviceAction.notify(ref, "✋ Ответьте сами · " + conversation.getPeerName(),
                    reason + "\nЧерновик: " + draft.getText()));
        }
        return List.of(
                DeviceAction.notify(ref, titlePrefix + conversation.getPeerName(), draft.getText()),
                DeviceAction.copy(ref, draft.getText()));
    }
}
