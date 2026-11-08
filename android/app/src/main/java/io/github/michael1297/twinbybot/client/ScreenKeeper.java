package io.github.michael1297.twinbybot.client;

import java.text.DateFormat;
import java.util.Date;

import android.accessibilityservice.AccessibilityService;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Keeps the screen on while Twinby is in front and changing, and for {@link #IDLE_MS} after its last change.
 * <p>
 * The screen-on wake lock alone is ignored by many phones (it is deprecated, and Android 14+ drops it for apps
 * without a visible window), so the main means is a window with {@code FLAG_KEEP_SCREEN_ON}: a 1×1 accessibility
 * overlay that is fully transparent and does not take touches. Android treats such a window as invisible when it
 * marks touches as obscured, so taps and swipes in Twinby do not carry the "obscured" flags.
 * <p>
 * Every {@link #CHECK_MS} it looks at the active window and lets the screen sleep once Twinby is no longer in front.
 */
final class ScreenKeeper {

    private static final String TAG = "TwinbyBot";
    static final long IDLE_MS = 10 * 60 * 1000;
    private static final long CHECK_MS = 30_000;

    private static volatile String state = "ещё не включался";

    private final AccessibilityService service;
    private final BotSettings settings;
    private final Handler main;
    private final WindowManager windows;
    private final PowerManager.WakeLock lock;
    private final Runnable check = this::check;

    private View overlay;
    /** The system refused the window once; do not try again on every event. */
    private boolean overlayRefused;
    private long lastChange;

    @SuppressWarnings("deprecation") // SCREEN_BRIGHT_WAKE_LOCK: a backup for phones where it still works
    ScreenKeeper(AccessibilityService service, BotSettings settings, Handler main) {
        this.service = service;
        this.settings = settings;
        this.main = main;
        this.windows = service.getSystemService(WindowManager.class);
        this.lock = service.getSystemService(PowerManager.class).newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ON_AFTER_RELEASE, "TwinbyBot:screen");
        this.lock.setReferenceCounted(false);
    }

    /** For the settings screen: whether the screen is being kept on and how. */
    static String state() {
        return state;
    }

    /** Twinby's screen changed. */
    void onTwinbyChanged() {
        if (!settings.keepScreenOn()) {
            if (overlay != null || lock.isHeld()) {
                stop("выключено в настройках");
            }
            return;
        }
        lastChange = SystemClock.elapsedRealtime();
        lock.acquire(IDLE_MS);
        if (overlay == null && !overlayRefused) {
            show();
        }
        main.removeCallbacks(check);
        main.postDelayed(check, CHECK_MS);
    }

    private void show() {
        View view = new View(service);
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(1, 1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                        | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        // Fully transparent and not touchable: does not count as a window over Twinby for its touches.
        params.alpha = 0f;
        params.setTitle("TwinbyBot:screen");
        try {
            windows.addView(view, params);
            overlay = view;
            setState("экран не гаснет (окно + wake lock)");
        } catch (RuntimeException e) {
            Log.w(TAG, "keep-screen-on window not added", e);
            overlayRefused = true;
            setState("окно не добавлено (" + e.getMessage() + "), только wake lock — может не сработать");
        }
    }

    private void check() {
        if (!settings.keepScreenOn()) {
            stop("выключено в настройках");
        } else if (SystemClock.elapsedRealtime() - lastChange > IDLE_MS) {
            stop("Twinby не менялся " + IDLE_MS / 60_000 + " минут, экран может погаснуть");
        } else if (!isTwinbyInFront()) {
            stop("Twinby не на экране");
        } else {
            main.postDelayed(check, CHECK_MS);
        }
    }

    @SuppressWarnings("deprecation") // recycle() is a no-op from API 33 but still needed below it
    private boolean isTwinbyInFront() {
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root == null) {
            return false;
        }
        try {
            return root.getPackageName() != null
                    && ObserverService.TWINBY_PACKAGE.equals(root.getPackageName().toString());
        } finally {
            root.recycle();
        }
    }

    void stop(String why) {
        main.removeCallbacks(check);
        if (overlay != null) {
            try {
                windows.removeView(overlay);
            } catch (RuntimeException e) {
                Log.w(TAG, "keep-screen-on window not removed", e);
            }
            overlay = null;
        }
        if (lock.isHeld()) {
            lock.release();
        }
        setState("отпущен: " + why);
    }

    private static void setState(String value) {
        state = value + " (" + DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date()) + ")";
    }
}
