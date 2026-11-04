package io.github.michael1297.twinbybot.profile;

/**
 * A profile as read from the screen.
 *
 * @param compatibility Twinby's own compatibility percentage, when the card shows it
 * @param fingerprint   stable id for de-duplication; Twinby user ids are not visible in the UI
 */
public record ProfileCard(
        String name,
        Integer age,
        String bio,
        Integer compatibility,
        String rawText,
        String fingerprint) {
}
