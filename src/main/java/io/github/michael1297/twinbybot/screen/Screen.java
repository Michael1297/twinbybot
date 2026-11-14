package io.github.michael1297.twinbybot.screen;

import java.util.List;
import java.util.Locale;

import io.github.michael1297.twinbybot.device.ObserveRequest;
import io.github.michael1297.twinbybot.device.UiNode;

/** Read-only view over one observation with the text helpers the classifiers and parsers need. */
public final class Screen {

    public static final String TWINBY_PACKAGE = "com.twinby";

    private final ObserveRequest request;
    private final List<String> lines;
    private final String lowerText;
    private final int[] parents;

    public Screen(ObserveRequest request) {
        this.request = request;
        this.lines = request.nodes().stream()
                .flatMap(node -> linesOf(node).stream())
                .toList();
        this.lowerText = String.join("\n", lines).toLowerCase(Locale.ROOT);
        this.parents = parentsByDepth(request.nodes());
    }

    /** Non-empty, stripped lines of one node's text and description. */
    public static List<String> linesOf(UiNode node) {
        return node.label().lines()
                .map(String::strip)
                .filter(line -> !line.isEmpty())
                .toList();
    }

    /**
     * The tree comes flattened in pre-order with depths, so a node's parent is the closest earlier node one level up.
     * Older clients sent only nodes with text, so parents may be missing ({@code -1}).
     */
    private static int[] parentsByDepth(List<UiNode> nodes) {
        int[] parents = new int[nodes.size()];
        for (int i = 0; i < nodes.size(); i++) {
            parents[i] = -1;
            for (int j = i - 1; j >= 0; j--) {
                if (nodes.get(j).depth() == nodes.get(i).depth() - 1) {
                    parents[i] = j;
                    break;
                }
                if (nodes.get(j).depth() < nodes.get(i).depth() - 1) {
                    break;
                }
            }
        }
        return parents;
    }

    /** Index of the node's parent, or {@code -1} for a root or when the client did not send it. */
    public int parentOf(int index) {
        return parents[index];
    }

    /** Exclusive end of the node's subtree in the pre-order list: its descendants are {@code index+1 .. end-1}. */
    public int subtreeEnd(int index) {
        List<UiNode> nodes = request.nodes();
        int depth = nodes.get(index).depth();
        int end = index + 1;
        while (end < nodes.size() && nodes.get(end).depth() > depth) {
            end++;
        }
        return end;
    }

    public ObserveRequest request() {
        return request;
    }

    public List<UiNode> nodes() {
        return request.nodes();
    }

    /** Every non-empty text line on screen, in tree order. */
    public List<String> lines() {
        return lines;
    }

    public boolean contains(String fragment) {
        return lowerText.contains(fragment.toLowerCase(Locale.ROOT));
    }

    public boolean containsAny(String... fragments) {
        for (String fragment : fragments) {
            if (contains(fragment)) {
                return true;
            }
        }
        return false;
    }

    public long countOf(String... fragments) {
        long count = 0;
        for (String fragment : fragments) {
            if (contains(fragment)) {
                count++;
            }
        }
        return count;
    }

    public boolean hasEditableField() {
        return request.nodes().stream().anyMatch(UiNode::editable);
    }

    /** A text input in the lower part of the screen, where a chat keeps its message field. */
    public boolean hasBottomInput() {
        int threshold = (int) (height() * 0.55);
        return request.nodes().stream()
                .anyMatch(n -> n.editable() && n.bounds() != null && n.bounds().centerY() > threshold);
    }

    public boolean isTwinby() {
        return request.packageName() == null || TWINBY_PACKAGE.equalsIgnoreCase(request.packageName());
    }

    public int width() {
        return request.screenWidth();
    }

    public int height() {
        return request.screenHeight();
    }
}
