package io.github.michael1297.twinbybot.device;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * What the phone saw on screen.
 *
 * @param screenshotBase64 PNG/JPEG of the screen; absent when the app sets FLAG_SECURE or the client skips it
 * @param autoSwipe        the phone has auto-swipe switched on and its gesture service enabled; without it the
 *                         server answers with hints, so a card is never marked swiped for nothing
 * @param closeAds         the phone also wants ads closed automatically (only acted on together with autoSwipe)
 * @param activity         class name of the foreground window, e.g. an ad SDK's {@code ...AdActivity}; may be null
 * @param limits           auto-swipe limits from the app's settings; null from older clients (the last ones sent,
 *                         or the defaults, stay in force)
 */
public record ObserveRequest(
        @NotBlank String deviceId,
        String packageName,
        int screenWidth,
        int screenHeight,
        @NotNull List<UiNode> nodes,
        String screenshotBase64,
        String screenshotMime,
        boolean autoSwipe,
        boolean closeAds,
        String activity,
        SwipeLimits limits) {
}
