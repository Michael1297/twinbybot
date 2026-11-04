package io.github.michael1297.twinbybot.client;

import java.io.ByteArrayOutputStream;
import java.text.DateFormat;
import java.util.Date;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;

/**
 * Optional service that may take screenshots (Android 11+), so profiles can be scored by their photos too.
 * Kept apart from the reading service so the screenshot capability is only present when the person enables it.
 */
public class ScreenshotService extends AccessibilityService {

    /** A JPEG of the screen, base64 without line breaks. */
    static final class Shot {
        final String mime;
        final String base64;

        Shot(String mime, String base64) {
            this.mime = mime;
            this.base64 = base64;
        }
    }

    interface Callback {
        /** @param shot null when no screenshot could be taken; the observation is then sent without one */
        void done(Shot shot);
    }

    private static final String TAG = "TwinbyBot";
    /** Enough to see faces, small enough to send with every observation. */
    private static final int MAX_WIDTH = 720;
    private static final int JPEG_QUALITY = 70;
    /** Android allows one accessibility screenshot per second. */
    private static final long MIN_INTERVAL_MS = 1100;

    private static volatile ScreenshotService instance;
    private static volatile String lastResult = "ещё не было";

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private long lastShotAt;

    /** The running service, or null when it is not enabled in accessibility settings. */
    static ScreenshotService instance() {
        return instance;
    }

    /** What happened to the last screenshot, for the settings screen. */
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
        worker.shutdownNow();
        super.onDestroy();
    }

    void capture(Callback callback) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            record("нужен Android 11 или новее");
            callback.done(null);
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (now - lastShotAt < MIN_INTERVAL_MS) {
            callback.done(null);
            return;
        }
        lastShotAt = now;
        takeScreenshot(Display.DEFAULT_DISPLAY, worker, new TakeScreenshotCallback() {
            @Override
            public void onSuccess(ScreenshotResult result) {
                Shot shot = null;
                try (HardwareBuffer buffer = result.getHardwareBuffer()) {
                    Bitmap hardware = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                    shot = hardware == null ? null : encode(hardware);
                } catch (RuntimeException e) {
                    Log.w(TAG, "screenshot encoding failed", e);
                    record("ошибка обработки: " + e.getMessage());
                }
                callback.done(shot);
            }

            @Override
            public void onFailure(int errorCode) {
                record("Android не дал снимок, код " + errorCode);
                callback.done(null);
            }
        });
    }

    private static Shot encode(Bitmap hardware) {
        Bitmap bitmap = hardware.copy(Bitmap.Config.ARGB_8888, false);
        hardware.recycle();
        if (bitmap.getWidth() > MAX_WIDTH) {
            int height = Math.round(bitmap.getHeight() * (MAX_WIDTH / (float) bitmap.getWidth()));
            Bitmap scaled = Bitmap.createScaledBitmap(bitmap, MAX_WIDTH, height, true);
            bitmap.recycle();
            bitmap = scaled;
        }
        try {
            if (isBlank(bitmap)) {
                // Secure windows (FLAG_SECURE) come out black: nothing for the model to look at.
                record("экран чёрный: Twinby запрещает скриншоты на этом экране");
                return null;
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out);
            byte[] jpeg = out.toByteArray();
            record("снято, " + (jpeg.length / 1024) + " КБ");
            return new Shot("image/jpeg", Base64.encodeToString(jpeg, Base64.NO_WRAP));
        } finally {
            bitmap.recycle();
        }
    }

    /** True when (almost) every sampled pixel is black. */
    private static boolean isBlank(Bitmap bitmap) {
        int dark = 0;
        int total = 0;
        for (int i = 1; i <= 10; i++) {
            for (int j = 1; j <= 10; j++) {
                int pixel = bitmap.getPixel(bitmap.getWidth() * i / 11, bitmap.getHeight() * j / 11);
                int brightness = ((pixel >> 16) & 0xff) + ((pixel >> 8) & 0xff) + (pixel & 0xff);
                total++;
                if (brightness < 30) {
                    dark++;
                }
            }
        }
        return dark >= total * 0.97;
    }

    private static void record(String result) {
        lastResult = result + " в " + DateFormat.getTimeInstance(DateFormat.MEDIUM).format(new Date());
        Log.i(TAG, "screenshot " + lastResult);
    }
}
