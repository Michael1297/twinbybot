package io.github.michael1297.twinbybot.notify;

/**
 * Out-of-band messages for the person: things that need attention even when the phone app is not in front.
 * The log implementation is the default; a Telegram one plugs in here later.
 */
public interface Notifier {

    void send(String title, String text);
}
