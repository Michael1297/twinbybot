package io.github.michael1297.twinbybot.chat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import io.github.michael1297.twinbybot.device.UiNode;
import io.github.michael1297.twinbybot.screen.Screen;

/**
 * Reads the open chat: header name and message bubbles. Direction is inferred from bubble alignment
 * (closer to the right edge means ours). Heuristic until checked against real dumps.
 */
@Component
public class ChatScreenParser {

    public record ChatLine(ChatMessage.Direction direction, String text) {
    }

    public record ChatScreen(String peerName, List<ChatLine> lines, boolean empty) {
    }

    private static final double HEADER_FRACTION = 0.15;
    private static final Pattern TIME_OR_DATE = Pattern.compile(
            "^(\\d{1,2}:\\d{2}|сегодня.*|вчера.*|\\d{1,2} [а-я]+( \\d{4})?|онлайн|в сети.*|был[аи]? в сети.*)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Set<String> CHROME = Set.of("назад", "сообщение", "сообщение...", "отправить", "чаты");
    private static final String EMPTY_CHAT_MARKER = "Напишите интересное сообщение";

    public Optional<ChatScreen> parse(Screen screen) {
        int width = screen.width();
        int headerBottom = (int) (screen.height() * HEADER_FRACTION);
        int inputTop = screen.nodes().stream()
                .filter(UiNode::editable)
                .filter(n -> n.bounds() != null)
                .mapToInt(n -> n.bounds().top())
                .min()
                .orElse(screen.height());

        String peerName = screen.nodes().stream()
                .filter(n -> n.bounds() != null && n.bounds().centerY() < headerBottom && !n.editable())
                .flatMap(n -> cleanLines(n).stream())
                .filter(line -> Character.isLetter(line.charAt(0)))
                .findFirst()
                .orElse(null);
        if (peerName == null) {
            return Optional.empty();
        }

        boolean empty = screen.contains(EMPTY_CHAT_MARKER);
        List<ChatLine> lines = new ArrayList<>();
        if (!empty) {
            screen.nodes().stream()
                    .filter(n -> n.bounds() != null && !n.editable())
                    .filter(n -> n.bounds().centerY() > headerBottom && n.bounds().centerY() < inputTop)
                    .sorted(Comparator.comparingInt(n -> n.bounds().top()))
                    .forEach(n -> {
                        String text = String.join("\n", cleanLines(n));
                        if (!text.isEmpty()) {
                            lines.add(new ChatLine(directionOf(n.bounds(), width), text));
                        }
                    });
        }
        return Optional.of(new ChatScreen(peerName, lines, empty && lines.isEmpty()));
    }

    private static ChatMessage.Direction directionOf(UiNode.Bounds b, int screenWidth) {
        int leftGap = b.left();
        int rightGap = screenWidth - b.right();
        return rightGap < leftGap ? ChatMessage.Direction.OUT : ChatMessage.Direction.IN;
    }

    private static List<String> cleanLines(UiNode node) {
        return node.label().lines()
                .map(String::strip)
                .filter(line -> !line.isEmpty())
                .filter(line -> !CHROME.contains(line.toLowerCase(Locale.ROOT)))
                .filter(line -> !TIME_OR_DATE.matcher(line).matches())
                .toList();
    }
}
