package io.github.michael1297.twinbybot.client;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityEvent;

/**
 * Optional gesture service for auto-like mode. Twinby's anti-bot module detects accessibility services
 * that can perform gestures and the gestures themselves; the person enables this knowingly in system settings.
 */
public class AutoSwipeService extends AccessibilityService {

    private static final long SWIPE_DURATION_MS = 300;

    private static volatile AutoSwipeService instance;

    /** The running service, or null when it is not enabled in accessibility settings. */
    static AutoSwipeService instance() {
        return instance;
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
        float y = metrics.heightPixels * 0.55f;
        Path path = new Path();
        path.moveTo(metrics.widthPixels * 0.5f, y);
        path.lineTo(metrics.widthPixels * (right ? 0.95f : 0.05f), y);
        GestureDescription.StrokeDescription stroke = new GestureDescription.StrokeDescription(path, 0,
                SWIPE_DURATION_MS);
        dispatchGesture(new GestureDescription.Builder().addStroke(stroke).build(), null, null);
    }

    void back() {
        performGlobalAction(GLOBAL_ACTION_BACK);
    }
}
