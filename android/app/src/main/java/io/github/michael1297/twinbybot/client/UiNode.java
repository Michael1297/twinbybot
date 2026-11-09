package io.github.michael1297.twinbybot.client;

import org.json.JSONException;
import org.json.JSONObject;

/** One accessibility node as the server's /api/v1/observe expects it. */
public final class UiNode {

    final String text;
    final String contentDescription;
    final String className;
    final int left;
    final int top;
    final int right;
    final int bottom;
    final boolean clickable;
    final boolean editable;
    final boolean selected;
    final int depth;
    /** Placeholder of an input field ("Сообщение..."): Flutter exposes it as hint text, not as text. */
    final String hint;
    /**
     * Android resource id, e.g. "com.twinby:id/ad_feedback". Flutter's own widgets have none; native views inside
     * Twinby's Flutter screen (the Yandex ad card in the feed) keep theirs.
     */
    final String viewId;

    public UiNode(String text, String contentDescription, String className, int left, int top, int right, int bottom,
            boolean clickable, boolean editable, boolean selected, int depth) {
        this(text, contentDescription, className, left, top, right, bottom, clickable, editable, selected, depth,
                null, null);
    }

    public UiNode(String text, String contentDescription, String className, int left, int top, int right, int bottom,
            boolean clickable, boolean editable, boolean selected, int depth, String hint, String viewId) {
        this.hint = hint;
        this.viewId = viewId;
        this.text = text;
        this.contentDescription = contentDescription;
        this.className = className;
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        this.clickable = clickable;
        this.editable = editable;
        this.selected = selected;
        this.depth = depth;
    }

    JSONObject toJson() throws JSONException {
        JSONObject bounds = new JSONObject()
                .put("left", left)
                .put("top", top)
                .put("right", right)
                .put("bottom", bottom);
        return new JSONObject()
                .put("text", orNull(text))
                .put("contentDescription", orNull(contentDescription))
                .put("className", orNull(className))
                .put("bounds", bounds)
                .put("clickable", clickable)
                .put("editable", editable)
                .put("selected", selected)
                .put("depth", depth)
                .put("hint", orNull(hint))
                .put("viewId", orNull(viewId));
    }

    private static Object orNull(String value) {
        return value == null ? JSONObject.NULL : value;
    }
}
