package io.github.michael1297.twinbybot.client;

/** A command from the server; mirrors the server's DeviceAction record. */
public final class DeviceAction {

    public enum Type {
        NOTIFY,
        COPY_TEXT,
        SWIPE_RIGHT,
        SWIPE_LEFT,
        BACK,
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

    public DeviceAction(Type type, String title, String text, long delayMs, String ref) {
        this.type = type;
        this.title = title;
        this.text = text;
        this.delayMs = delayMs;
        this.ref = ref;
    }

    @Override
    public String toString() {
        return "DeviceAction{" + type + ", ref=" + ref + "}";
    }
}
