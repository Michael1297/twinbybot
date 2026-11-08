package io.github.michael1297.twinbybot.client;

import java.util.UUID;

import android.content.Context;
import android.content.SharedPreferences;

/** Connection settings, the auto-swipe switch and its limits, stored in SharedPreferences. */
public final class BotSettings {

    private static final String KEY_SERVER_URL = "server_url";
    private static final String KEY_TOKEN = "device_token";
    private static final String KEY_AUTO_SWIPE = "auto_swipe";
    private static final String KEY_CLOSE_ADS = "close_ads";
    private static final String KEY_KEEP_SCREEN_ON = "keep_screen_on";
    private static final String KEY_DEVICE_ID = "device_id";
    private static final String KEY_MAX_LIKES = "max_likes_per_day";
    private static final String KEY_MIN_DELAY = "min_delay_s";
    private static final String KEY_MAX_DELAY = "max_delay_s";

    static final int DEFAULT_MAX_LIKES = 30;
    static final int DEFAULT_MIN_DELAY_S = 4;
    static final int DEFAULT_MAX_DELAY_S = 11;
    static final int MAX_LIKES_LIMIT = 500;
    /** Shortest pause the app accepts between gestures, so a typo cannot make the bot swipe non-stop. */
    static final int MIN_DELAY_FLOOR_S = 1;
    static final int MAX_DELAY_CEILING_S = 120;

    private final SharedPreferences prefs;

    public BotSettings(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences("twinbybot", Context.MODE_PRIVATE);
    }

    /**
     * Base URL including the Tomcat context path, e.g. {@code https://bot.example.com/twinby-bot}
     * or {@code http://203.0.113.10:8080/twinby-bot}.
     */
    public String serverUrl() {
        return prefs.getString(KEY_SERVER_URL, "");
    }

    public void setServerUrl(String value) {
        String url = value.trim();
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        prefs.edit().putString(KEY_SERVER_URL, url).apply();
    }

    public String deviceToken() {
        return prefs.getString(KEY_TOKEN, "");
    }

    public void setDeviceToken(String value) {
        prefs.edit().putString(KEY_TOKEN, value.trim()).apply();
    }

    /** Off by default. Even when on, swipes need the separate AutoSwipeService to be enabled. */
    public boolean autoSwipe() {
        return prefs.getBoolean(KEY_AUTO_SWIPE, false);
    }

    public void setAutoSwipe(boolean value) {
        prefs.edit().putBoolean(KEY_AUTO_SWIPE, value).apply();
    }

    /** Close ads by tapping their close button; works only together with auto-swipe. Off by default. */
    public boolean closeAds() {
        return prefs.getBoolean(KEY_CLOSE_ADS, false);
    }

    public void setCloseAds(boolean value) {
        prefs.edit().putBoolean(KEY_CLOSE_ADS, value).apply();
    }

    /** Keep the screen on while Twinby is in front. On by default. */
    public boolean keepScreenOn() {
        return prefs.getBoolean(KEY_KEEP_SCREEN_ON, true);
    }

    public void setKeepScreenOn(boolean value) {
        prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, value).apply();
    }

    /** Likes by auto-swipe per day; after that the server gives hints instead. */
    public int maxLikesPerDay() {
        return prefs.getInt(KEY_MAX_LIKES, DEFAULT_MAX_LIKES);
    }

    /** Shortest pause before a gesture, seconds. */
    public int minDelaySeconds() {
        return prefs.getInt(KEY_MIN_DELAY, DEFAULT_MIN_DELAY_S);
    }

    /** Longest pause before a gesture, seconds; each pause is random between the two. */
    public int maxDelaySeconds() {
        return prefs.getInt(KEY_MAX_DELAY, DEFAULT_MAX_DELAY_S);
    }

    /**
     * Saves the limits, kept within sane bounds: 0..{@value #MAX_LIKES_LIMIT} likes, pauses
     * {@value #MIN_DELAY_FLOOR_S}..{@value #MAX_DELAY_CEILING_S} s, the longest not shorter than the shortest.
     */
    public void setLimits(int maxLikes, int minDelaySeconds, int maxDelaySeconds) {
        int likes = clamp(maxLikes, 0, MAX_LIKES_LIMIT);
        int min = clamp(minDelaySeconds, MIN_DELAY_FLOOR_S, MAX_DELAY_CEILING_S);
        int max = clamp(maxDelaySeconds, min, MAX_DELAY_CEILING_S);
        prefs.edit().putInt(KEY_MAX_LIKES, likes).putInt(KEY_MIN_DELAY, min).putInt(KEY_MAX_DELAY, max).apply();
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public String deviceId() {
        String id = prefs.getString(KEY_DEVICE_ID, null);
        if (id == null) {
            id = UUID.randomUUID().toString();
            prefs.edit().putString(KEY_DEVICE_ID, id).apply();
        }
        return id;
    }

    public boolean isConfigured() {
        return isValidUrl(serverUrl()) && !deviceToken().isEmpty();
    }

    static boolean isValidUrl(String url) {
        return url.startsWith("https://") || url.startsWith("http://");
    }

    public boolean isCleartext() {
        return serverUrl().startsWith("http://");
    }
}
