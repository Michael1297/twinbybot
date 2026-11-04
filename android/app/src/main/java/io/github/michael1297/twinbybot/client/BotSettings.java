package io.github.michael1297.twinbybot.client;

import java.util.UUID;

import android.content.Context;
import android.content.SharedPreferences;

/** Connection settings and the auto-swipe switch, stored in SharedPreferences. */
public final class BotSettings {

    private static final String KEY_SERVER_URL = "server_url";
    private static final String KEY_TOKEN = "device_token";
    private static final String KEY_AUTO_SWIPE = "auto_swipe";
    private static final String KEY_CLOSE_ADS = "close_ads";
    private static final String KEY_KEEP_SCREEN_ON = "keep_screen_on";
    private static final String KEY_DEVICE_ID = "device_id";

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
