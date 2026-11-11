package io.github.michael1297.twinbybot.screen;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Predicate;

import io.github.michael1297.twinbybot.device.UiNode;

/**
 * An ad on screen found by its sponsored label ("Реклама"), or by its legal marking (erid, ИНН/ОГРН) when it has no
 * label: that node and the container that holds the ad.
 *
 * @param labelNode index of the node with the label or marking
 * @param root      index of the ad's container; equals {@code labelNode} when none was found
 * @param bounds    the container's bounds; null when there is none (the label's parent already holds the profile, or
 *                  a client that sends only text nodes)
 */
public record AdCard(int labelNode, int root, UiNode.Bounds bounds) {

    /** Without a profile on screen: the closest card-sized container around the label. */
    public static Optional<AdCard> find(Screen screen) {
        return find(screen, OptionalInt.empty());
    }

    /**
     * @param profileHeader node with the profile's "Name, age", if a profile is on screen. Twinby can put an ad inside
     *                      the profile card's subtree; then the ad's container is the highest one around the label
     *                      that holds neither the profile's header nor the tab bar.
     */
    public static Optional<AdCard> find(Screen screen, OptionalInt profileHeader) {
        Optional<AdCard> labelled = find(screen, profileHeader, ScreenClassifier::isAdLabel);
        // Twinby's own promos may carry only the legal marking: ".\nООО "ТВИНБИ"\nИНН …\nerid: …", no "Реклама".
        return labelled.isPresent() ? labelled : find(screen, profileHeader, ScreenClassifier::isAdMarking);
    }

    private static Optional<AdCard> find(Screen screen, OptionalInt profileHeader, Predicate<String> mark) {
        List<UiNode> nodes = screen.nodes();
        for (int i = 0; i < nodes.size(); i++) {
            if (Screen.linesOf(nodes.get(i)).stream().noneMatch(mark)) {
                continue;
            }
            // Twinby's feed card merges its text into the card node itself: "Реклама\nЗаберите бонус\n…\nerid: …" is
            // the description of the card-sized node, which is then the ad's own container.
            boolean cardItself = isLarge(screen, nodes.get(i).bounds());
            int root = cardItself ? i
                    : profileHeader.isPresent() ? ownSubtree(screen, i, profileHeader.getAsInt())
                    : closestLarge(screen, i);
            UiNode.Bounds bounds = root == i && !cardItself ? null : nodes.get(root).bounds();
            return Optional.of(new AdCard(i, root, bounds));
        }
        return Optional.empty();
    }

    private static int closestLarge(Screen screen, int label) {
        for (int p = screen.parentOf(label); p >= 0; p = screen.parentOf(p)) {
            if (isLarge(screen, screen.nodes().get(p).bounds())) {
                return p;
            }
        }
        return label;
    }

    private static int ownSubtree(Screen screen, int label, int header) {
        int root = label;
        for (int p = screen.parentOf(label); p >= 0; p = screen.parentOf(p)) {
            int end = screen.subtreeEnd(p);
            if ((header >= p && header < end) || holdsTabBar(screen, p, end)) {
                break;
            }
            root = p;
        }
        return root;
    }

    /** Twinby's bottom tabs: "Вкладка 1 из 5" / navigationBar-Feed. */
    private static boolean holdsTabBar(Screen screen, int from, int to) {
        for (int i = from; i < to; i++) {
            String label = screen.nodes().get(i).label().toLowerCase(Locale.ROOT);
            if (label.contains("navigationbar-") || label.matches("(?s).*вкладка \\d+ из \\d+.*")) {
                return true;
            }
        }
        return false;
    }

    /** A container the size of a feed card: at least half the screen wide and a quarter high. */
    private static boolean isLarge(Screen screen, UiNode.Bounds b) {
        return b != null && b.right() - b.left() >= screen.width() * 0.5
                && b.bottom() - b.top() >= screen.height() * 0.25;
    }

    /** Card-sized, so it covers the feed rather than being a banner. */
    public boolean isCard(Screen screen) {
        return isLarge(screen, bounds);
    }
}
