package io.github.michael1297.twinbybot.ai;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import io.github.michael1297.twinbybot.device.UiNode;
import io.github.michael1297.twinbybot.screen.Screen;

/**
 * Reads an open chat with the model when the layout rules could not: who the chat is with and which messages
 * are ours. The screen text goes in with each line's position (header, left, right), the answer is cached per
 * screen text, so a chat costs one request per new state.
 */
@Component
public class ChatReader {

    public record Message(
            @JsonPropertyDescription("True if the phone owner wrote it (usually right-aligned)") boolean fromMe,
            @JsonPropertyDescription("Message text without time stamps") String text) {
    }

    public record Answer(
            @JsonPropertyDescription("True if this is an open chat with one person") boolean isChat,
            @JsonPropertyDescription("The other person's name from the chat header; empty if unknown") String peerName,
            @JsonPropertyDescription("Messages oldest first; empty if the chat has none yet") List<Message> messages) {
    }

    private static final Logger log = LoggerFactory.getLogger(ChatReader.class);
    private static final int MAX_LINES = 120;
    private static final int CACHE_SIZE = 100;

    private final AiClient ai;
    private final boolean enabled;
    private final Map<String, Answer> cache = new LinkedHashMap<>(CACHE_SIZE, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Answer> eldest) {
            return size() > CACHE_SIZE;
        }
    };

    public ChatReader(AiClient ai, @Value("${twinby.chat.ai-reader:true}") boolean enabled) {
        this.ai = ai;
        this.enabled = enabled;
    }

    /** Empty when switched off, AI is not configured, or the model says this is not a chat. */
    public Optional<Answer> read(Screen screen) {
        if (!enabled || !ai.isConfigured()) {
            return Optional.empty();
        }
        String described = describe(screen);
        Answer answer;
        synchronized (cache) {
            answer = cache.get(described);
        }
        if (answer == null) {
            answer = ai.complete(Prompts.render("chat-reader.md", Map.of()), described, List.of(), Answer.class);
            log.info("AI chat read: isChat={} peer={} messages={}", answer.isChat(), answer.peerName(),
                    answer.messages() == null ? 0 : answer.messages().size());
            synchronized (cache) {
                cache.put(described, answer);
            }
        }
        if (!answer.isChat() || answer.peerName() == null || answer.peerName().isBlank()) {
            return Optional.empty();
        }
        return Optional.of(answer);
    }

    /** One line per text line on screen, top to bottom, tagged with where on the screen it sits. */
    static String describe(Screen screen) {
        StringBuilder sb = new StringBuilder();
        int width = Math.max(1, screen.width());
        int header = (int) (screen.height() * 0.15);
        int count = 0;
        for (UiNode node : screen.nodes()) {
            if (node.bounds() == null || node.editable()) {
                continue;
            }
            List<String> lines = Screen.linesOf(node);
            if (lines.isEmpty()) {
                continue;
            }
            UiNode.Bounds b = node.bounds();
            String place;
            if (b.centerY() < header) {
                place = "шапка";
            } else {
                int leftGap = b.left();
                int rightGap = width - b.right();
                if (Math.abs(leftGap - rightGap) < width * 0.08) {
                    place = "по центру";
                } else {
                    place = rightGap < leftGap ? "справа" : "слева";
                }
            }
            for (String line : lines) {
                if (count++ >= MAX_LINES) {
                    return sb.append("…\n").toString();
                }
                sb.append('[').append(place).append("] ").append(line).append('\n');
            }
        }
        return sb.toString();
    }
}
