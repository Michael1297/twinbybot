package io.github.michael1297.twinbybot.device;

import java.util.List;

import io.github.michael1297.twinbybot.screen.ScreenType;

/**
 * @param status short state line for the client's persistent notification, e.g. "copilot" or "paused: LIKES_LIMIT"
 */
public record ObserveResponse(ScreenType screen, String status, List<DeviceAction> actions) {

    public static ObserveResponse of(ScreenType screen, String status, List<DeviceAction> actions) {
        return new ObserveResponse(screen, status, List.copyOf(actions));
    }
}
