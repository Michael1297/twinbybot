package io.github.michael1297.twinbybot.client;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import android.accessibilityservice.AccessibilityService;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Read-only accessibility service: when Twinby's screen settles, sends what is on it to the server
 * and hands the answer to {@link ActionExecutor}. Has no gesture capability by design.
 */
public class ObserverService extends AccessibilityService {

    static final String TWINBY_PACKAGE = "com.twinby";

    private static final String TAG = "TwinbyBot";
    private static final long SETTLE_DELAY_MS = 700;
    /**
     * An unchanged screen is sent again after this long: the server retries a swipe or an ad that did not go away.
     * After every answer the screen is looked at again this long later, even if nothing on it changed.
     */
    private static final long RESEND_SAME_SCREEN_MS = 30_000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicBoolean inFlight = new AtomicBoolean(false);
    private final Runnable capture = this::captureAndSend;

    private BotSettings settings;
    private BotApi api;
    private ActionExecutor executor;
    private ExecutorService network;
    private ScreenKeeper screenKeeper;

    private int lastSignature;
    private long lastSentAt;
    private boolean pendingWhileBusy;
    /** Class of Twinby's foreground window, e.g. an ad SDK's AdActivity for a full-screen ad. */
    private String activity;

    @Override
    protected void onServiceConnected() {
        settings = new BotSettings(this);
        api = new BotApi(settings);
        executor = new ActionExecutor(this, settings);
        network = Executors.newSingleThreadExecutor();
        screenKeeper = new ScreenKeeper(this, settings, main);
        Notifications.ensureChannels(this);
        Notifications.status(this, settings.isConfigured() ? "подключение…" : "не настроен сервер");
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getPackageName() == null || !TWINBY_PACKAGE.equals(event.getPackageName().toString())) {
            return;
        }
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && event.getClassName() != null) {
            activity = event.getClassName().toString();
        }
        if (screenKeeper != null) {
            screenKeeper.onTwinbyChanged();
        }
        // Debounce: Flutter fires many content-changed events per frame during animations.
        main.removeCallbacks(capture);
        main.postDelayed(capture, SETTLE_DELAY_MS);
    }

    @SuppressWarnings("deprecation") // recycle() is a no-op from API 33 but still needed below it
    private void captureAndSend() {
        if (settings == null || !settings.isConfigured()) {
            return;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            return;
        }
        Snapshot snapshot;
        try {
            if (root.getPackageName() == null || !TWINBY_PACKAGE.equals(root.getPackageName().toString())) {
                return;
            }
            snapshot = ScreenReader.read(root);
        } finally {
            root.recycle();
        }

        String window = activity;
        int signature = 31 * snapshot.signature() + (window == null ? 0 : window.hashCode());
        long now = SystemClock.elapsedRealtime();
        if (signature == lastSignature && now - lastSentAt < RESEND_SAME_SCREEN_MS) {
            return;
        }
        if (!inFlight.compareAndSet(false, true)) {
            // The server is still thinking about the previous screen; look again when it answers.
            pendingWhileBusy = true;
            return;
        }
        lastSignature = signature;
        lastSentAt = now;
        boolean canSwipe = settings.autoSwipe() && AutoSwipeService.instance() != null;
        boolean closeAds = canSwipe && settings.closeAds();

        // With the screenshot service enabled, the observation goes out with a picture of the screen.
        ScreenshotService shooter = ScreenshotService.instance();
        if (shooter == null) {
            send(snapshot, canSwipe, closeAds, window, null);
        } else {
            shooter.capture(shot -> send(snapshot, canSwipe, closeAds, window, shot));
        }
    }

    private void send(Snapshot snapshot, boolean canSwipe, boolean closeAds, String window,
            ScreenshotService.Shot shot) {
        network.execute(() -> {
            ObserveResponse response = null;
            Exception error = null;
            try {
                response = api.observe(snapshot, canSwipe, closeAds, window, shot);
            } catch (Exception e) {
                error = e;
            }
            ObserveResponse result = response;
            Exception failure = error;
            main.post(() -> onAnswer(result, failure));
        });
    }

    private void onAnswer(ObserveResponse response, Exception error) {
        inFlight.set(false);
        if (response != null) {
            String status = response.status;
            if (settings.autoSwipe() && AutoSwipeService.instance() == null) {
                // The switch alone is not enough: without the gesture service the server is told we cannot swipe.
                status += "\nАвтосвайп: включите сервис «TwinbyBot: автосвайп» в специальных возможностях";
            }
            Notifications.status(this, status);
            executor.execute(response.actions);
        } else {
            Log.w(TAG, "observe failed", error);
            Notifications.status(this, "нет связи с сервером: " + (error == null ? "" : error.getMessage()));
        }
        if (pendingWhileBusy) {
            pendingWhileBusy = false;
            main.postDelayed(capture, SETTLE_DELAY_MS);
        } else {
            // A screen that stands still fires no events: a card whose swipe did not take, or one that came back
            // after an ad was closed, would sit there forever. Look again once the same screen may be sent again,
            // so the server can retry; any event before that replaces this with the usual short debounce.
            main.removeCallbacks(capture);
            main.postDelayed(capture, RESEND_SAME_SCREEN_MS + SETTLE_DELAY_MS);
        }
    }

    @Override
    public void onInterrupt() {
        main.removeCallbacks(capture);
    }

    @Override
    public void onDestroy() {
        main.removeCallbacksAndMessages(null);
        if (network != null) {
            network.shutdownNow();
        }
        if (screenKeeper != null) {
            screenKeeper.stop("сервис чтения экрана выключен");
        }
        Notifications.clearStatus(this);
        super.onDestroy();
    }
}
