package io.github.michael1297.twinbybot.client;

import java.util.ArrayList;
import java.util.List;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Flattens the accessibility tree (for Flutter apps: the Semantics tree) in pre-order, with each node's depth.
 * Containers without text are kept too: the server rebuilds the tree from depths to tell which text belongs to
 * which card (the feed keeps the next card rendered under the current one).
 */
final class ScreenReader {

    private static final int MAX_NODES = 1500;
    private static final int MAX_DEPTH = 40;

    private ScreenReader() {
    }

    static Snapshot read(AccessibilityNodeInfo root) {
        Rect screen = new Rect();
        root.getBoundsInScreen(screen);
        List<UiNode> nodes = new ArrayList<>();
        walk(root, 0, nodes);
        CharSequence pkg = root.getPackageName();
        return new Snapshot(pkg == null ? "" : pkg.toString(), screen.width(), screen.height(), nodes);
    }

    @SuppressWarnings("deprecation") // recycle() is a no-op from API 33 but still needed below it
    private static void walk(AccessibilityNodeInfo node, int depth, List<UiNode> out) {
        if (out.size() >= MAX_NODES || depth > MAX_DEPTH || !node.isVisibleToUser()) {
            return;
        }
        String text = nonBlank(node.getText());
        String description = nonBlank(node.getContentDescription());
        Rect b = new Rect();
        node.getBoundsInScreen(b);
        CharSequence className = node.getClassName();
        out.add(new UiNode(text, description, className == null ? null : className.toString(),
                b.left, b.top, b.right, b.bottom,
                node.isClickable(), node.isEditable(), node.isSelected(), depth, nonBlank(node.getHintText()),
                nonBlank(node.getViewIdResourceName())));
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) {
                continue;
            }
            try {
                walk(child, depth + 1, out);
            } finally {
                child.recycle();
            }
        }
    }

    private static String nonBlank(CharSequence value) {
        if (value == null) {
            return null;
        }
        String s = value.toString();
        return s.trim().isEmpty() ? null : s;
    }
}
