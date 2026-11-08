package io.github.michael1297.twinbybot.policy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import io.github.michael1297.twinbybot.device.SwipeLimits;
import io.github.michael1297.twinbybot.profile.DecisionRepository;
import io.github.michael1297.twinbybot.profile.Verdict;
import io.github.michael1297.twinbybot.screen.ScreenType;

/**
 * What the bot may do right now. Limit and blocking screens pause it; blocking-type screens pause it
 * until a person resumes explicitly.
 */
@Component
public class PolicyEngine {

    private static final Logger log = LoggerFactory.getLogger(PolicyEngine.class);

    /** Pause length meaning "until a person calls resume". */
    public static final Duration UNTIL_RESUMED = Duration.ofSeconds(-1);

    static final String PAUSED_UNTIL = "paused_until";
    static final String PAUSE_REASON = "pause_reason";
    private static final Instant FOREVER = Instant.parse("9999-12-31T00:00:00Z");

    static final String LIMITS = "swipe_limits";

    private final AppStateStore state;
    private final DecisionRepository decisions;
    private final Clock clock;
    /** The phone's latest limits; kept in app_state so the status and stats pages know them after a restart. */
    private volatile SwipeLimits limits;

    public PolicyEngine(AppStateStore state, DecisionRepository decisions, Clock clock) {
        this.state = state;
        this.decisions = decisions;
        this.clock = clock;
    }

    /** How long a screen stops the bot; empty when it does not. */
    public static Optional<Duration> pauseFor(ScreenType screen) {
        return switch (screen) {
            case ANOMALY_LIMIT -> Optional.of(Duration.ofHours(24));
            case LIKES_LIMIT -> Optional.of(Duration.ofHours(12));
            case MESSAGE_RATE_LIMIT -> Optional.of(Duration.ofHours(1));
            // A person has to look at these.
            case BLOCKED, RESTRICTED, VERIFICATION, CAPTCHA -> Optional.of(UNTIL_RESUMED);
            default -> Optional.empty();
        };
    }

    public void pause(ScreenType reason, Duration duration) {
        Instant until = UNTIL_RESUMED.equals(duration) ? FOREVER : clock.instant().plus(duration);
        state.put(PAUSED_UNTIL, until.toString());
        state.put(PAUSE_REASON, reason.name());
    }

    public void resume() {
        state.remove(PAUSED_UNTIL);
        state.remove(PAUSE_REASON);
    }

    public Optional<Pause> currentPause() {
        Optional<Instant> until = state.get(PAUSED_UNTIL).map(Instant::parse);
        if (until.isEmpty() || !until.get().isAfter(clock.instant())) {
            return Optional.empty();
        }
        String reason = state.get(PAUSE_REASON).orElse("UNKNOWN");
        return Optional.of(new Pause(reason, until.get().equals(FOREVER) ? null : until.get()));
    }

    /** @param until null means "until resumed by a person" */
    public record Pause(String reason, Instant until) {
    }

    /** Limits as set in the Android app; {@link SwipeLimits#DEFAULT} until a phone has sent them. */
    public SwipeLimits limits() {
        SwipeLimits current = limits;
        if (current == null) {
            current = state.get(LIMITS).map(PolicyEngine::decodeOrDefault).orElse(SwipeLimits.DEFAULT);
            limits = current;
        }
        return current;
    }

    /** The phone sent its limits with an observation: use them from now on. Null (older clients) keeps the last. */
    public void updateLimits(SwipeLimits phone) {
        if (phone == null) {
            return;
        }
        SwipeLimits next = phone.normalized();
        if (!next.equals(limits())) {
            state.put(LIMITS, next.encode());
            limits = next;
            log.info("Auto-swipe limits from the phone: {} likes a day, pauses {}-{} ms", next.maxAutoLikesPerDay(),
                    next.minActionDelayMs(), next.maxActionDelayMs());
        }
    }

    private static SwipeLimits decodeOrDefault(String value) {
        try {
            return SwipeLimits.decode(value);
        } catch (RuntimeException e) {
            return SwipeLimits.DEFAULT;
        }
    }

    public int maxAutoLikesPerDay() {
        return limits().maxAutoLikesPerDay();
    }

    /**
     * Whether the server may answer with a gesture right now. The phone decides whether it wants gestures at all
     * (the auto-swipe switch in the app, sent as {@code autoSwipe}); the server only enforces pauses and the cap.
     */
    public boolean canAutoSwipe() {
        return currentPause().isEmpty() && autoLikesToday() < maxAutoLikesPerDay();
    }

    public long autoLikesToday() {
        ZoneId zone = clock.getZone();
        Instant startOfDay = LocalDate.now(clock).atStartOfDay(zone).toInstant();
        return decisions.countByVerdictAndExecutedTrueAndCreatedAtAfter(Verdict.LIKE, startOfDay);
    }

    /** Human-like pause before a gesture. */
    public long nextActionDelayMs() {
        SwipeLimits current = limits();
        long min = current.minActionDelayMs();
        long max = Math.max(min + 1, current.maxActionDelayMs());
        return ThreadLocalRandom.current().nextLong(min, max);
    }
}
