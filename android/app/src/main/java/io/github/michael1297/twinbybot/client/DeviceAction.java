package io.github.michael1297.twinbybot.client;

/** A command from the server; mirrors the server's DeviceAction record. */
public final class DeviceAction {

    public enum Type {
        NOTIFY,
        COPY_TEXT,
        SWIPE_RIGHT,
        SWIPE_LEFT,
        BACK,
        /** Tap at (x, y), e.g. an ad's close button. */
        TAP,
        STOP,
        /** Anything a newer server sends that this client does not know. */
        UNKNOWN
    }

    final Type type;
    final String title;
    final String text;
    final long delayMs;
    /** Stable key of what the action is about, e.g. {@code draft:7}; null means "always run". */
    final String ref;
    /** Screen coordinates for TAP; -1 when absent. */
    final int x;
    final int y;

    public DeviceAction(Type type, String title, String text, long delayMs, String ref) {
        this(type, title, text, delayMs, ref, -1, -1);
    }

    public DeviceAction(Type type, String title, String text, long delayMs, String ref, int x, int y) {
        this.type = type;
        this.title = title;
        this.text = text;
        this.delayMs = delayMs;
        this.ref = ref;
        this.x = x;
        this.y = y;
    }

    @Override
    public String toString() {
        return "DeviceAction{" + type + ", ref=" + ref + "}";
    }
}
