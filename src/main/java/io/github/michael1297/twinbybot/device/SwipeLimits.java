package io.github.michael1297.twinbybot.device;

/**
 * Auto-swipe limits set in the Android app and sent with every observation.
 *
 * @param maxAutoLikesPerDay likes by swipe per day; after that the server gives hints instead
 * @param minActionDelayMs   shortest pause before a gesture
 * @param maxActionDelayMs   longest pause before a gesture; each pause is random between the two
 */
public record SwipeLimits(int maxAutoLikesPerDay, long minActionDelayMs, long maxActionDelayMs) {

    /** Until a phone has sent its own. */
    public static final SwipeLimits DEFAULT = new SwipeLimits(30, 4_000, 11_000);

    /** No negative values, and the longest pause is not shorter than the shortest. */
    public SwipeLimits normalized() {
        long min = Math.max(0, minActionDelayMs);
        return new SwipeLimits(Math.max(0, maxAutoLikesPerDay), min, Math.max(min, maxActionDelayMs));
    }

    public String encode() {
        return maxAutoLikesPerDay + "," + minActionDelayMs + "," + maxActionDelayMs;
    }

    public static SwipeLimits decode(String value) {
        String[] parts = value.split(",");
        return new SwipeLimits(Integer.parseInt(parts[0]), Long.parseLong(parts[1]), Long.parseLong(parts[2]));
    }
}
