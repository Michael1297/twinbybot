package io.github.michael1297.twinbybot.client;

import java.text.DateFormat;
import java.util.Date;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;

/**
 * Optional gesture service for auto-like mode. Twinby's anti-bot module detects accessibility services
 * that can perform gestures and the gestures themselves; the person enables this knowingly in system settings.
 */
public class AutoSwipeService extends AccessibilityService {

    private static final String TAG = "TwinbyBot";
    /** Twinby's card swiper needs a long, fast drag; a short one snaps the card back. */
    private static final float SWIPE_FROM = 0.2f;
    private static final float SWIPE_TO = 0.98f;
    private static final float SWIPE_Y = 0.5f;
    private static final long SWIPE_DURATION_MS = 250;
    private static final long TAP_DURATION_MS = 60;

    private static volatile AutoSwipeService instance;
    private static volatile String lastResult = "ещё не было";

    /** The running service, or null when it is not enabled in accessibility settings. */
    static AutoSwipeService instance() {
        return instance;
    }

    /** What happened to the last gesture, for the settings screen. */
    static String lastResult() {
        return lastResult;
    }

    @Override
    protected void onServiceConnected() {
        instance = this;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        if (instance == this) {
            instance = null;
        }
        super.onDestroy();
    }

    void swipe(boolean right) {
        DisplayMetrics metrics = getResources().getDisplayMetrics();
        float width = metrics.widthPixels;
        float y = metrics.heightPixels * SWIPE_Y;
        Path path = new Path();
        path.moveTo(width * (right ? SWIPE_FROM : 1 - SWIPE_FROM), y);
        path.lineTo(width * (right ? SWIPE_TO : 1 - SWIPE_TO), y);
        dispatch(path, SWIPE_DURATION_MS, right ? "свайп вправо" : "свайп влево");
    }

    /**
     * A short tap: an ad's close button or the dismiss button of Twinby's pop-up.
     *
     * @param what shown as the last gesture on the settings screen
     */
    void tap(int x, int y, String what) {
        Path path = new Path();
        path.moveTo(x, y);
        dispatch(path, TAP_DURATION_MS, what);
    }

    private void dispatch(Path path, long durationMs, String name) {
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, durationMs))
                .build();
        boolean accepted = dispatchGesture(gesture, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription description) {
                record(name + ": выполнен");
            }

            @Override
            public void onCancelled(GestureDescription description) {
                record(name + ": отменён системой");
                Notifications.alert(AutoSwipeService.this, "Автосвайп не сработал",
                        "Android отменил жест. Проверьте, что Twinby открыт на ленте и экран не заблокирован.");
            }
        }, null);
        if (!accepted) {
            record(name + ": жест не принят");
        }
    }

    void back() {
        performGlobalAction(GLOBAL_ACTION_BACK);
        record("назад: выполнено");
    }

    private static void record(String result) {
        lastResult = result + " в " + DateFormat.getTimeInstance(DateFormat.MEDIUM).format(new Date());
        Log.i(TAG, "auto-swipe " + lastResult);
    }
}
