package io.github.michael1297.twinbybot.screen;

import java.util.List;
import java.util.Optional;

import io.github.michael1297.twinbybot.device.UiNode;

/**
 * An ad on screen found by its sponsored label ("Реклама"): the label's node and the closest large container
 * around it, which is the ad card itself in the feed.
 *
 * @param labelNode index of the node with the label
 * @param root      index of the card's container; equals {@code labelNode} when no large container was found
 * @param bounds    the card's bounds; null when the label is not inside a large container (a banner, or a client
 *                  that sends only text nodes)
 */
public record AdCard(int labelNode, int root, UiNode.Bounds bounds) {

    public static Optional<AdCard> find(Screen screen) {
        List<UiNode> nodes = screen.nodes();
        for (int i = 0; i < nodes.size(); i++) {
            if (Screen.linesOf(nodes.get(i)).stream().noneMatch(ScreenClassifier::isAdLabel)) {
                continue;
            }
            for (int p = screen.parentOf(i); p >= 0; p = screen.parentOf(p)) {
                if (isLarge(screen, nodes.get(p).bounds())) {
                    return Optional.of(new AdCard(i, p, nodes.get(p).bounds()));
                }
            }
            return Optional.of(new AdCard(i, i, null));
        }
        return Optional.empty();
    }

    /** A container the size of a feed card: at least half the screen wide and a quarter high. */
    private static boolean isLarge(Screen screen, UiNode.Bounds b) {
        return b != null && b.right() - b.left() >= screen.width() * 0.5
                && b.bottom() - b.top() >= screen.height() * 0.25;
    }

    public boolean isCard() {
        return bounds != null;
    }
}
