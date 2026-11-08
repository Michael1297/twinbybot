package io.github.michael1297.twinbybot.client;

import java.util.List;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/** Runs the server's actions on the phone. Gestures only happen through {@link AutoSwipeService}. */
final class ActionExecutor {

    private static final String TAG = "TwinbyBot";

    private final Context context;
    private final BotSettings settings;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final RefTracker refs = new RefTracker(500);

    ActionExecutor(Context context, BotSettings settings) {
        this.context = context;
        this.settings = settings;
    }

    void execute(List<DeviceAction> actions) {
        for (DeviceAction action : actions) {
            if (!refs.firstTime(action)) {
                continue;
            }
            switch (action.type) {
                case NOTIFY -> Notifications.hint(context, action.ref, nonNull(action.title), nonNull(action.text));
                case COPY_TEXT -> copy(action.text);
                case STOP -> Notifications.alert(context,
                        action.title == null ? "Бот остановлен" : action.title, nonNull(action.text));
                case SWIPE_RIGHT, SWIPE_LEFT, BACK, TAP -> gesture(action);
                case UNKNOWN -> Log.w(TAG, "Unknown action from server: " + action);
            }
        }
    }

    private void copy(String text) {
        if (text == null) {
            return;
        }
        ClipboardManager clipboard = context.getSystemService(ClipboardManager.class);
        clipboard.setPrimaryClip(ClipData.newPlainText("TwinbyBot", text));
    }

    private void gesture(DeviceAction action) {
        AutoSwipeService swiper = AutoSwipeService.instance();
        if (!settings.autoSwipe() || swiper == null) {
            // The switch is off or the gesture service is not running: never swipe, whatever the server sent.
            Log.i(TAG, "Ignoring " + action.type + ": auto-swipe is off on this phone");
            return;
        }
        if (action.type == DeviceAction.Type.TAP && (action.x < 0 || action.y < 0)) {
            Log.i(TAG, "Ignoring TAP without coordinates");
            return;
        }
        boolean adTap = action.ref != null && action.ref.startsWith("ad-");
        if (action.type == DeviceAction.Type.TAP && adTap && !settings.closeAds()) {
            // Closing ads has its own switch; other taps (Twinby's pop-ups) need only auto-swipe.
            Log.i(TAG, "Ignoring TAP: closing ads is off on this phone");
            return;
        }
        main.postDelayed(() -> {
            switch (action.type) {
                case SWIPE_RIGHT -> swiper.swipe(true);
                case SWIPE_LEFT -> swiper.swipe(false);
                case BACK -> swiper.back();
                case TAP -> swiper.tap(action.x, action.y, adTap ? "закрытие рекламы" : "закрытие окна Twinby");
                default -> {
                }
            }
        }, Math.max(0, action.delayMs));
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }
}
