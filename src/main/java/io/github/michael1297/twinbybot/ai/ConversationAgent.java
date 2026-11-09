package io.github.michael1297.twinbybot.ai;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import io.github.michael1297.twinbybot.chat.ChatMessage;
import io.github.michael1297.twinbybot.config.BotProperties;
import io.github.michael1297.twinbybot.profile.Profile;

/** Drafts openers and replies. Never sends anything itself. */
@Component
public class ConversationAgent {

    public record Suggestion(String message, boolean handoff, String handoffReason) {
    }

    /** The model's answer; described to the model as a JSON schema. */
    public record Answer(
            @JsonPropertyDescription("The draft message") String message,
            @JsonPropertyDescription("True if the person should answer themselves") boolean handoff,
            @JsonPropertyDescription("Why the person should answer; empty if handoff is false") String handoffReason) {
    }

    /** Topics where the person should take over, whatever the model says. */
    private static final List<String> HANDOFF_MARKERS = List.of(
            "телефон", "номер", "встрет", "свидан", "созвон", "позвон", "телеграм", "whatsapp", "ватсап",
            "инстаграм", "инсту", "instagram", "ты бот", "вы бот", "нейросет", "chatgpt", "гпт");

    private final AiClient ai;
    private final BotProperties.Conversation props;
    /** twinby.ai.chat-model: a separate (e.g. stronger) model for drafts; blank = the provider's default. */
    private final String chatModel;
    /** How the person writes, from {@code twinby.conversation.persona} (a file). */
    private final String persona;

    public ConversationAgent(AiClient ai, BotProperties properties) {
        this.ai = ai;
        this.props = properties.conversation();
        this.chatModel = properties.ai() == null ? null : properties.ai().chatModel();
        this.persona = Prompts.text(props.persona());
    }

    /**
     * @param peerProfile what we know about the match from the feed; may be null
     * @param history     chronological, oldest first; empty for an opener
     */
    public Suggestion draft(String peerName, Profile peerProfile, List<ChatMessage> history) {
        String system = Prompts.render("conversation.md", Map.of("persona", persona));
        Answer answer = ai.complete(system, describe(peerName, peerProfile, history), List.of(), Answer.class,
                chatModel);

        boolean handoff = answer.handoff();
        String reason = answer.handoffReason() == null ? "" : answer.handoffReason();
        String marker = lastIncomingMarker(history);
        if (marker != null && !handoff) {
            handoff = true;
            reason = "В сообщении собеседника: «" + marker + "»";
        }
        return new Suggestion(answer.message() == null ? "" : answer.message(), handoff, reason);
    }

    static String lastIncomingMarker(List<ChatMessage> history) {
        for (int i = history.size() - 1; i >= 0; i--) {
            ChatMessage message = history.get(i);
            if (message.getDirection() == ChatMessage.Direction.IN) {
                String text = message.getText().toLowerCase(Locale.ROOT);
                return HANDOFF_MARKERS.stream().filter(text::contains).findFirst().orElse(null);
            }
        }
        return null;
    }

    private static String describe(String peerName, Profile profile, List<ChatMessage> history) {
        StringBuilder sb = new StringBuilder();
        sb.append("Собеседник: ").append(peerName).append('\n');
        if (profile != null) {
            if (profile.getAge() != null) {
                sb.append("Возраст: ").append(profile.getAge()).append('\n');
            }
            sb.append("Анкета:\n").append(profile.getBio() == null || profile.getBio().isBlank()
                    ? "(пусто)" : profile.getBio()).append('\n');
        } else {
            sb.append("Анкета: неизвестна\n");
        }
        if (history.isEmpty()) {
            sb.append("\nПереписки ещё нет. Нужно первое сообщение.");
        } else {
            sb.append("\nПереписка (старые сверху):\n");
            for (ChatMessage message : history) {
                sb.append(message.getDirection() == ChatMessage.Direction.OUT ? "Я: " : "Собеседник: ")
                        .append(message.getText()).append('\n');
            }
            sb.append("\nНужен следующий ответ от меня.");
        }
        return sb.toString();
    }
}
