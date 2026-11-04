package io.github.michael1297.twinbybot.device;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * What the phone saw on screen.
 *
 * @param screenshotBase64 PNG/JPEG of the screen; absent when the app sets FLAG_SECURE or the client skips it
 * @param autoSwipe        the phone has auto-swipe switched on and its gesture service enabled; without it the
 *                         server sends hints even when auto-like is on, so a card is never marked swiped for nothing
 */
public record ObserveRequest(
        @NotBlank String deviceId,
        String packageName,
        int screenWidth,
        int screenHeight,
        @NotNull List<UiNode> nodes,
        String screenshotBase64,
        String screenshotMime,
        boolean autoSwipe) {
}
