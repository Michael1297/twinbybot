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

import io.github.michael1297.twinbybot.ai.ConversationAgent;
import io.github.michael1297.twinbybot.ai.OpenAiClient;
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
    private final Notifier notifier;
    private final BotProperties.Conversation props;
    private final Clock clock;

    public ChatAdvisor(ChatScreenParser parser, ConversationRepository conversations, ChatMessageRepository messages,
            DraftRepository drafts, ProfileRepository profiles, DecisionRepository decisions, ConversationAgent agent,
            Notifier notifier, BotProperties properties, Clock clock) {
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

        Optional<Draft> opener = drafts.findFirstByConversationAndReplyToIsNullOrderByIdDesc(conversation);
        Draft draft = opener.isPresent() ? opener.get() : createDraft(conversation, null, List.of());
        return draft == null ? List.of() : toActions(conversation, draft, "Новая пара: ");
    }

    public List<DeviceAction> onChat(Screen screen) {
        Optional<ChatScreenParser.ChatScreen> parsed = parser.parse(screen);
        if (parsed.isEmpty()) {
            return List.of();
        }
        ChatScreenParser.ChatScreen chat = parsed.get();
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
            return opener == null ? List.of() : toActions(saved, opener, "Первое сообщение: ");
        }
        if (last.getDirection() == ChatMessage.Direction.OUT) {
            // Our turn is done; wait for the match to answer.
            return List.of();
        }
        Optional<Draft> existing = drafts.findFirstByConversationAndReplyToOrderByIdDesc(conversation, last);
        Draft draft = existing.isPresent() ? existing.get() : createDraft(conversation, last, history(conversation));
        return draft == null ? List.of() : toActions(conversation, draft, "Ответ: ");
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

    private Draft createDraft(Conversation conversation, ChatMessage replyTo, List<ChatMessage> history) {
        try {
            ConversationAgent.Suggestion suggestion =
                    agent.draft(conversation.getPeerName(), conversation.getProfile(), history);
            if (suggestion.handoff()) {
                notifier.send("Нужен человек: " + conversation.getPeerName(), suggestion.handoffReason());
            }
            return drafts.save(new Draft(conversation, replyTo, suggestion.message(), suggestion.handoff(),
                    suggestion.handoffReason(), clock.instant()));
        } catch (OpenAiClient.OpenAiException e) {
            log.warn("Drafting failed for {}: {}", conversation.getPeerName(), e.getMessage());
            return null;
        }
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
