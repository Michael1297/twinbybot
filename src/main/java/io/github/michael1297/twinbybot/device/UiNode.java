package io.github.michael1297.twinbybot.device;

/**
 * One node of the accessibility tree as the Android client sees it (Flutter exposes Semantics, not resource ids).
 * The client sends the tree flattened in pre-order; {@code depth} keeps the nesting.
 *
 * @param hint placeholder of an input field ("Сообщение..."); Flutter exposes it as hint text, not as text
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
        String hint) {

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
