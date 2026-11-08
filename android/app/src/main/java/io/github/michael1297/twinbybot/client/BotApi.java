package io.github.michael1297.twinbybot.client;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import org.json.JSONException;
import org.json.JSONObject;

/** Blocking HTTP calls to the TwinbyBot server; call off the main thread. */
public final class BotApi {

    public static final class ApiException extends IOException {
        ApiException(String message) {
            super(message);
        }
    }

    private final BotSettings settings;

    public BotApi(BotSettings settings) {
        this.settings = settings;
    }

    /** @param shot screenshot to attach, or null */
    public ObserveResponse observe(Snapshot snapshot, boolean autoSwipe, boolean closeAds, String activity,
            ScreenshotService.Shot shot) throws IOException {
        try {
            JSONObject json = snapshot.toJson(settings.deviceId(), autoSwipe, closeAds, activity);
            json.put("limits", new JSONObject()
                    .put("maxAutoLikesPerDay", settings.maxLikesPerDay())
                    .put("minActionDelayMs", settings.minDelaySeconds() * 1000L)
                    .put("maxActionDelayMs", settings.maxDelaySeconds() * 1000L));
            if (shot != null) {
                json.put("screenshotBase64", shot.base64).put("screenshotMime", shot.mime);
            }
            String body = json.toString();
            return ObserveResponse.parse(request("POST", "/api/v1/observe", body));
        } catch (JSONException e) {
            throw new ApiException("Некорректный JSON: " + e.getMessage());
        }
    }

    /** Raw JSON, shown as-is on the settings screen. */
    public String status() throws IOException {
        return request("GET", "/api/v1/status", null);
    }

    public String resume() throws IOException {
        return request("POST", "/api/v1/resume", null);
    }

    private String request(String method, String path, String body) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(settings.serverUrl() + path).openConnection();
        try {
            connection.setRequestMethod(method);
            connection.setConnectTimeout(5_000);
            // Scoring and drafting call OpenAI on the server, which can take a while.
            connection.setReadTimeout(90_000);
            connection.setRequestProperty("X-Device-Token", settings.deviceToken());
            connection.setRequestProperty("Accept", "application/json");
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            int code = connection.getResponseCode();
            if (code < 200 || code > 299) {
                throw new ApiException(code == 401 ? "Неверный токен устройства" : "Сервер ответил " + code);
            }
            try (InputStream in = connection.getInputStream()) {
                return readAll(in);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int read;
        while ((read = in.read(chunk)) != -1) {
            buffer.write(chunk, 0, read);
        }
        return buffer.toString(StandardCharsets.UTF_8.name());
    }
}
