package io.github.michael1297.twinbybot.profile;

/**
 * A profile as read from the screen.
 *
 * @param compatibility     Twinby's own compatibility percentage, when the card shows it
 * @param fingerprint       stable id for de-duplication: from {@code twinbyId} when the card shows it, otherwise from
 *                          name, age and bio
 * @param legacyFingerprint the name, age and bio fingerprint every profile used to get; profiles stored before the
 *                          Twinby id was used are found by it
 * @param twinbyId          Twinby's own profile id, the long number Twinby puts first on a loaded card; null when the
 *                          card does not show it (yet)
 */
public record ProfileCard(
        String name,
        Integer age,
        String bio,
        Integer compatibility,
        String rawText,
        String fingerprint,
        String legacyFingerprint,
        String twinbyId) {
}
