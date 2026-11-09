package io.github.michael1297.twinbybot.device;

import com.fasterxml.jackson.annotation.JsonCreator;

/**
 * One node of the accessibility tree as the Android client sees it. The client sends the tree flattened in
 * pre-order; {@code depth} keeps the nesting.
 *
 * @param hint   placeholder of an input field ("Сообщение..."); Flutter exposes it as hint text, not as text
 * @param viewId Android resource id ("com.twinby:id/ad_feedback"). Flutter's own widgets have none; native views
 *               embedded in the Flutter screen (the Yandex ad card in the feed) keep theirs. Null from older clients.
 */
public record UiNode(
        String text,
        String contentDescription,
        String className,
        Bounds bounds,
        boolean clickable,
        boolean editable,
        boolean selected,
        int depth,
        String hint,
        String viewId) {

    /** The canonical constructor reads JSON: "viewId" may be missing. */
    @JsonCreator
    public UiNode {
    }

    public UiNode(String text, String contentDescription, String className, Bounds bounds, boolean clickable,
            boolean editable, boolean selected, int depth, String hint) {
        this(text, contentDescription, className, bounds, clickable, editable, selected, depth, hint, null);
    }

    /** The id's own name: "ad_feedback" for "com.twinby:id/ad_feedback"; empty without one. */
    public String idName() {
        if (viewId == null) {
            return "";
        }
        int slash = viewId.lastIndexOf('/');
        return slash < 0 ? viewId : viewId.substring(slash + 1);
    }

    public record Bounds(int left, int top, int right, int bottom) {

        public int centerX() {
            return (left + right) / 2;
        }

        public int centerY() {
            return (top + bottom) / 2;
        }
    }

    /** Text and content description, whichever are present, joined by a newline; an empty field shows its hint. */
    public String label() {
        boolean hasText = text != null && !text.isBlank();
        boolean hasDesc = contentDescription != null && !contentDescription.isBlank();
        if (hasText && hasDesc && !text.equals(contentDescription)) {
            return text + "\n" + contentDescription;
        }
        if (hasText || hasDesc) {
            return hasText ? text : contentDescription;
        }
        return hint != null && !hint.isBlank() ? hint : "";
    }
}
