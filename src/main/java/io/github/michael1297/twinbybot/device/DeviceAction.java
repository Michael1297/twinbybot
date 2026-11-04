package io.github.michael1297.twinbybot.device;

/**
 * A command for the Android client. In copilot mode the server only sends NOTIFY, COPY_TEXT and STOP;
 * SWIPE_*, BACK and TAP are produced only for a phone that sends autoSwipe=true (its auto-swipe switch is on).
 *
 * @param ref stable key of what the action is about (e.g. {@code decision:12}, {@code draft:7}); the same screen is
 *            observed many times, so the client shows a notification or copies text only once per ref
 * @param x   screen coordinates for TAP; null for other actions
 * @param y   screen coordinates for TAP; null for other actions
 */
public record DeviceAction(Type type, String title, String text, long delayMs, String ref, Integer x, Integer y) {

    public enum Type {
        NOTIFY,
        COPY_TEXT,
        SWIPE_RIGHT,
        SWIPE_LEFT,
        BACK,
        /** Tap at (x, y), e.g. an ad's close button. */
        TAP,
        STOP
    }

    public static DeviceAction notify(String ref, String title, String text) {
        return new DeviceAction(Type.NOTIFY, title, text, 0, ref, null, null);
    }

    public static DeviceAction copy(String ref, String text) {
        return new DeviceAction(Type.COPY_TEXT, null, text, 0, ref, null, null);
    }

    public static DeviceAction stop(String reason) {
        return new DeviceAction(Type.STOP, "Бот остановлен", reason, 0, "stop:" + reason, null, null);
    }

    public static DeviceAction gesture(Type type, long delayMs, String ref) {
        return new DeviceAction(type, null, null, delayMs, ref, null, null);
    }

    public static DeviceAction tap(int x, int y, long delayMs, String ref) {
        return new DeviceAction(Type.TAP, null, null, delayMs, ref, x, y);
    }
}
