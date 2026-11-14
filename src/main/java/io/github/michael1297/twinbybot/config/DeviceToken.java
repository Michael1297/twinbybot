package io.github.michael1297.twinbybot.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.stereotype.Component;

/**
 * The shared secret from {@code twinby.device-token}: the phone sends it in {@code X-Device-Token}, a person types it
 * on the web page's login form.
 */
@Component
public class DeviceToken {

    static final int MIN_LENGTH = 24;

    private final String value;

    public DeviceToken(BotProperties properties) {
        String token = properties.deviceToken();
        // The server faces the internet: refuse to start with a missing or guessable token.
        if (token == null || token.strip().length() < MIN_LENGTH) {
            throw new IllegalStateException("twinby.device-token (TWINBY_DEVICE_TOKEN) must be set to at least "
                    + MIN_LENGTH + " characters, e.g. the output of: openssl rand -hex 24");
        }
        this.value = token.strip();
    }

    /** Constant-time comparison, so the response time does not tell how much of a guess was right. */
    public boolean matches(String candidate) {
        return candidate != null && MessageDigest.isEqual(value.getBytes(StandardCharsets.UTF_8),
                candidate.getBytes(StandardCharsets.UTF_8));
    }

    String value() {
        return value;
    }
}
