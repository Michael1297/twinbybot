package io.github.michael1297.twinbybot.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Every /api call must carry the shared secret from {@code twinby.device-token} in {@code X-Device-Token}. */
@Component
public class DeviceTokenInterceptor implements HandlerInterceptor, WebMvcConfigurer {

    static final String HEADER = "X-Device-Token";
    static final int MIN_TOKEN_LENGTH = 24;

    private final byte[] expected;

    public DeviceTokenInterceptor(BotProperties properties) {
        String token = properties.deviceToken();
        // The server faces the internet: refuse to start with a missing or guessable token.
        if (token == null || token.strip().length() < MIN_TOKEN_LENGTH) {
            throw new IllegalStateException("twinby.device-token (TWINBY_DEVICE_TOKEN) must be set to at least "
                    + MIN_TOKEN_LENGTH + " characters, e.g. the output of: openssl rand -hex 24");
        }
        this.expected = token.strip().getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String token = request.getHeader(HEADER);
        if (token != null && MessageDigest.isEqual(expected, token.getBytes(StandardCharsets.UTF_8))) {
            return true;
        }
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        return false;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/**");
    }
}
