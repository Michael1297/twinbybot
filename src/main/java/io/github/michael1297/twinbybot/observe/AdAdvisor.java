package io.github.michael1297.twinbybot.observe;

import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import io.github.michael1297.twinbybot.device.DeviceAction;
import io.github.michael1297.twinbybot.device.UiNode;
import io.github.michael1297.twinbybot.policy.PolicyEngine;
import io.github.michael1297.twinbybot.screen.Screen;

/**
 * Closes ads for a phone in auto-swipe mode that asked for it: taps the close button in the top-right corner,
 * or swipes an in-feed ad card away when it has none (Twinby lets feed ads be closed by swipe).
 */
@Component
public class AdAdvisor {

    /** Center of the close button, in screen pixels. */
    public record CloseButton(int x, int y) {
    }

    private static final Pattern CLOSE_LABEL = Pattern.compile(
            "^(закрыть.*|close.*|.*close button|skip.*|пропустить.*|[x×✕✖╳])$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Same ad still on screen after this long: try again (the close button may appear after a countdown). */
    private static final long RETRY_MS = 15_000;

    private final PolicyEngine policy;
    private final Clock clock;

    public AdAdvisor(PolicyEngine policy, Clock clock) {
        this.policy = policy;
        this.clock = clock;
    }

    public List<DeviceAction> advise(Screen screen, boolean adActivity) {
        long attempt = clock.millis() / RETRY_MS;
        Optional<CloseButton> close = findCloseButton(screen);
        if (close.isPresent()) {
            CloseButton b = close.get();
            return List.of(DeviceAction.tap(b.x(), b.y(), policy.nextActionDelayMs(),
                    "ad-close:" + b.x() + "," + b.y() + ":" + attempt));
        }
        if (!adActivity) {
            // An ad card in the feed: swipe it away like a profile.
            return List.of(DeviceAction.gesture(DeviceAction.Type.SWIPE_LEFT, policy.nextActionDelayMs(),
                    "ad-swipe:" + attempt));
        }
        // Full-screen ad without a close button yet (countdown): wait for the next observation.
        return List.of();
    }

    /**
     * A small node in the top-right corner: one labelled "close"/"✕"/"skip" first, otherwise a clickable one
     * without text (ad SDKs often draw the cross as an unlabelled image button).
     */
    public Optional<CloseButton> findCloseButton(Screen screen) {
        int width = screen.width();
        int height = screen.height();
        if (width <= 0 || height <= 0) {
            return Optional.empty();
        }
        UiNode best = null;
        int bestRank = Integer.MAX_VALUE;
        for (UiNode node : screen.nodes()) {
            UiNode.Bounds b = node.bounds();
            if (b == null || b.right() <= b.left() || b.bottom() <= b.top()) {
                continue;
            }
            boolean topRight = b.centerX() > width * 0.70 && b.centerY() < height * 0.20;
            boolean small = b.right() - b.left() <= width * 0.25 && b.bottom() - b.top() <= height * 0.12;
            if (!topRight || !small) {
                continue;
            }
            String label = node.label().strip().toLowerCase(Locale.ROOT);
            int rank;
            if (!label.isEmpty() && CLOSE_LABEL.matcher(label).matches()) {
                rank = 0;
            } else if (label.isEmpty() && node.clickable()) {
                rank = 1;
            } else {
                continue;
            }
            // Prefer the better label, then the one closest to the corner.
            int corner = b.centerY() + (width - b.centerX());
            int score = rank * 100_000 + corner;
            if (score < bestRank) {
                bestRank = score;
                best = node;
            }
        }
        return Optional.ofNullable(best).map(n -> new CloseButton(n.bounds().centerX(), n.bounds().centerY()));
    }
}
