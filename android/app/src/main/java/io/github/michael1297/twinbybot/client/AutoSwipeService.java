package io.github.michael1297.twinbybot.client;

import java.text.DateFormat;
import java.util.Date;
import java.util.concurrent.ThreadLocalRandom;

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
    /**
     * Twinby's card swiper needs a long, fast drag; a short one snaps the card back. Every swipe is a little different
     * within these bounds, as a finger's would be: where it starts and ends (fractions of the screen, from the side
     * it leaves), its height on the card, a slight slope and bend, and its speed.
     */
    private static final float SWIPE_FROM_MIN = 0.15f;
    private static final float SWIPE_FROM_MAX = 0.27f;
    private static final float SWIPE_TO_MIN = 0.93f;
    private static final float SWIPE_TO_MAX = 0.99f;
    private static final float SWIPE_Y_MIN = 0.42f;
    private static final float SWIPE_Y_MAX = 0.6f;
    /** How far the end may sit above or below the start, and the middle bulge off the straight line. */
    private static final float SWIPE_SLOPE_MAX = 0.05f;
    private static final float SWIPE_BEND_MAX = 0.03f;
    private static final long SWIPE_DURATION_MIN_MS = 200;
    private static final long SWIPE_DURATION_MAX_MS = 320;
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
        float height = metrics.heightPixels;
        float from = between(SWIPE_FROM_MIN, SWIPE_FROM_MAX);
        float to = between(SWIPE_TO_MIN, SWIPE_TO_MAX);
        float startX = width * (right ? from : 1 - from);
        float endX = width * (right ? to : 1 - to);
        float startY = height * between(SWIPE_Y_MIN, SWIPE_Y_MAX);
        float endY = startY + height * between(-SWIPE_SLOPE_MAX, SWIPE_SLOPE_MAX);
        // A thumb draws an arc, not a ruler line: the middle of the path sits a little above or below.
        float bendY = (startY + endY) / 2 + height * between(-SWIPE_BEND_MAX, SWIPE_BEND_MAX);
        Path path = new Path();
        path.moveTo(startX, startY);
        path.quadTo((startX + endX) / 2, bendY, endX, endY);
        long duration = ThreadLocalRandom.current().nextLong(SWIPE_DURATION_MIN_MS, SWIPE_DURATION_MAX_MS + 1);
        dispatch(path, duration, right ? "свайп вправо" : "свайп влево");
    }

    private static float between(float min, float max) {
        return min + ThreadLocalRandom.current().nextFloat() * (max - min);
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
