package io.github.michael1297.twinbybot.client;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/**
 * Hints go to regular notifications rather than an overlay: an overlay above Twinby marks touches as obscured.
 */
final class Notifications {

    private static final String CHANNEL_HINTS = "hints";
    private static final String CHANNEL_ALERTS = "alerts";
    private static final String CHANNEL_STATUS = "status";
    private static final int ID_STATUS = 1;
    private static final int ID_ALERT = 2;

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

    static void hint(Context context, String ref, String title, String text) {
        int id = ref == null ? title.hashCode() : ref.hashCode();
        post(context, id, CHANNEL_HINTS, title, text, false);
    }

    static void alert(Context context, String title, String text) {
        post(context, ID_ALERT, CHANNEL_ALERTS, title, text, false);
    }

    static void status(Context context, String status) {
        post(context, ID_STATUS, CHANNEL_STATUS, "TwinbyBot", status, true);
    }

    static void clearStatus(Context context) {
        context.getSystemService(NotificationManager.class).cancel(ID_STATUS);
    }

    private static void post(Context context, int id, String channel, String title, String text, boolean ongoing) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (!manager.areNotificationsEnabled()) {
            return;
        }
        PendingIntent openApp = PendingIntent.getActivity(
                context, 0, new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(context, channel)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setOngoing(ongoing)
                .setOnlyAlertOnce(ongoing)
                .setAutoCancel(!ongoing)
                .setContentIntent(openApp)
                .build();
        manager.notify(id, notification);
    }
}
