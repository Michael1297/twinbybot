package io.github.michael1297.twinbybot.client;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/**
 * Hints go to regular notifications rather than an overlay: an overlay above Twinby marks touches as obscured.
 * Each kind of hint has one slot that the next hint replaces, so the shade holds at most one profile hint,
 * one chat draft and one other message instead of a growing pile; hints also expire on their own.
 */
final class Notifications {

    private static final String CHANNEL_HINTS = "hints";
    private static final String CHANNEL_ALERTS = "alerts";
    private static final String CHANNEL_STATUS = "status";
    private static final int ID_STATUS = 1;
    private static final int ID_ALERT = 2;
    private static final int ID_HINT_PROFILE = 3;
    private static final int ID_HINT_CHAT = 4;
    private static final int ID_HINT_OTHER = 5;
    private static final long HINT_TIMEOUT_MS = 10 * 60 * 1000;

    private Notifications() {
    }

    static void ensureChannels(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(
                CHANNEL_HINTS, "Подсказки и черновики", NotificationManager.IMPORTANCE_HIGH));
        manager.createNotificationChannel(new NotificationChannel(
                CHANNEL_ALERTS, "Остановки бота", NotificationManager.IMPORTANCE_HIGH));
        manager.createNotificationChannel(new NotificationChannel(
                CHANNEL_STATUS, "Состояние", NotificationManager.IMPORTANCE_MIN));
    }

    /** Replaces the previous hint of the same kind: refs look like {@code decision:12} or {@code draft:7}. */
    static void hint(Context context, String ref, String title, String text) {
        post(context, slotFor(ref), CHANNEL_HINTS, title, text, false, HINT_TIMEOUT_MS);
    }

    static int slotFor(String ref) {
        if (ref == null) {
            return ID_HINT_OTHER;
        }
        if (ref.startsWith("decision:")) {
            return ID_HINT_PROFILE;
        }
        if (ref.startsWith("draft:") || ref.startsWith("match:")) {
            return ID_HINT_CHAT;
        }
        return ID_HINT_OTHER;
    }

    static void alert(Context context, String title, String text) {
        post(context, ID_ALERT, CHANNEL_ALERTS, title, text, false, 0);
    }

    static void status(Context context, String status) {
        post(context, ID_STATUS, CHANNEL_STATUS, "TwinbyBot", status, true, 0);
    }

    static void clearStatus(Context context) {
        context.getSystemService(NotificationManager.class).cancel(ID_STATUS);
    }

    /** @param timeoutMs remove the notification after this long; 0 keeps it */
    private static void post(Context context, int id, String channel, String title, String text, boolean ongoing,
            long timeoutMs) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (!manager.areNotificationsEnabled()) {
            return;
        }
        PendingIntent openApp = PendingIntent.getActivity(
                context, 0, new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = new Notification.Builder(context, channel)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setOngoing(ongoing)
                .setOnlyAlertOnce(ongoing)
                .setAutoCancel(!ongoing)
                .setContentIntent(openApp);
        if (timeoutMs > 0) {
            builder.setTimeoutAfter(timeoutMs);
        }
        manager.notify(id, builder.build());
    }
}
