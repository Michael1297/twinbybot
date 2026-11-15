package io.github.michael1297.twinbybot.observe;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import io.github.michael1297.twinbybot.ai.AiClient;
import io.github.michael1297.twinbybot.ai.ProfileScore;
import io.github.michael1297.twinbybot.ai.ProfileScorer;
import io.github.michael1297.twinbybot.device.DeviceAction;
import io.github.michael1297.twinbybot.policy.PolicyEngine;
import io.github.michael1297.twinbybot.profile.Decision;
import io.github.michael1297.twinbybot.profile.DecisionRepository;
import io.github.michael1297.twinbybot.profile.Profile;
import io.github.michael1297.twinbybot.profile.ProfileCard;
import io.github.michael1297.twinbybot.profile.ProfileExtractor;
import io.github.michael1297.twinbybot.profile.ProfileRepository;
import io.github.michael1297.twinbybot.profile.Verdict;
import io.github.michael1297.twinbybot.screen.Screen;

/** Feed card on screen: score it once, then either hint the person or swipe (auto-like mode). */
@Component
@Slf4j
@RequiredArgsConstructor
public class FeedAdvisor {

    /** A card still on screen this long after the phone swiped it did not go away. */
    private static final long STUCK_MS = 20_000;
    /** Quick retries, {@link #STUCK_MS} apart; after them the user is told and retries slow down. */
    private static final int MAX_RETRIES = 2;
    private static final long SLOW_RETRY_MS = 60_000;
    /** How long a top card without a Twinby id is waited for before it is read as it is. */
    private static final long CARD_LOAD_WAIT_MS = 5_000;
    /** An unreadable feed card still on screen this long after its swipe is swiped again. */
    private static final long UNREADABLE_RETRY_MS = 30_000;

    /**
     * The swipe for a decision: when the phone performs it (sent plus the pause between actions), and how many times
     * it was sent again.
     */
    private record Sent(long at, int retries) {
    }

    private final ProfileExtractor extractor;
    private final ProfileRepository profiles;
    private final DecisionRepository decisions;
    private final ProfileScorer scorer;
    private final PolicyEngine policy;
    private final Clock clock;
    private final Cache<Long, Sent> sent = Caffeine.newBuilder().maximumSize(200).build();
    /** Screen (its text) -> when a top card without a Twinby id was first seen on it; see {@link #stillLoading}. */
    private final Cache<Integer, Long> unloaded = Caffeine.newBuilder().maximumSize(100)
            .expireAfterWrite(Duration.ofMinutes(10)).build();

    public List<DeviceAction> advise(Screen screen) {
        Optional<ProfileCard> card = extractor.extract(screen);
        if (card.isEmpty() || stillLoading(screen, card.get())) {
            return List.of();
        }
        Profile profile = stored(card.get())
                .orElseGet(() -> profiles.save(new Profile(card.get(), clock.instant())));

        Decision decision = decisions.findFirstByProfileOrderByCreatedAtDesc(profile).orElse(null);
        if (decision == null) {
            ProfileScore score;
            try {
                score = scorer.score(card.get(), screenshotOf(screen));
            } catch (AiClient.AiException e) {
                log.warn("Scoring failed for {}: {}", profile.getName(), e.getMessage());
                return List.of(DeviceAction.notify("ai-error", "ИИ недоступен", e.getMessage()));
            }
            decision = decisions.save(new Decision(profile, score.verdict(), score.score(),
                    String.join("\n", score.reasons()), String.join("\n", score.redFlags()), score.source(),
                    clock.instant()));
        }

        String ref = "decision:" + decision.getId();
        DeviceAction.Type gesture = decision.getVerdict() == Verdict.LIKE
                ? DeviceAction.Type.SWIPE_RIGHT : DeviceAction.Type.SWIPE_LEFT;
        if (decision.isExecuted()) {
            return screen.request().autoSwipe() ? retryIfStuck(profile, decision, gesture, ref) : List.of();
        }
        if (screen.request().autoSwipe() && policy.canAutoSwipe()) {
            decision.markExecuted();
            decisions.save(decision);
            long delay = policy.nextActionDelayMs();
            sent.put(decision.getId(), new Sent(clock.millis() + delay, 0));
            return List.of(DeviceAction.gesture(gesture, delay, ref));
        }
        return List.of(DeviceAction.notify(ref, hintTitle(profile, decision), hintText(decision)));
    }

    /**
     * The top card is known (its card id) but shows no Twinby id yet: it is still loading, and its half-read text
     * would make a second profile of the same person, scored and swiped again. Wait for the next frame. A card that
     * stays like that for {@link #CARD_LOAD_WAIT_MS} is taken as it is, so a card without an id cannot stop the bot.
     */
    private boolean stillLoading(Screen screen, ProfileCard card) {
        if (card.twinbyId() != null || ProfileExtractor.topProfileCard(screen).isEmpty()) {
            return false;
        }
        long now = clock.millis();
        long firstSeen = unloaded.get(screen.lines().hashCode(), key -> now);
        if (now - firstSeen < CARD_LOAD_WAIT_MS) {
            log.debug("{} card has no Twinby id yet: waiting for it to load", card.name());
            return true;
        }
        return false;
    }

    /** The stored profile: by its fingerprint, or by the name, age and bio one that profiles stored earlier have. */
    private Optional<Profile> stored(ProfileCard card) {
        Optional<Profile> profile = profiles.findByFingerprint(card.fingerprint());
        return profile.isPresent() || card.legacyFingerprint().equals(card.fingerprint()) ? profile
                : profiles.findByFingerprint(card.legacyFingerprint());
    }

    /**
     * A feed card the bot cannot read as a profile: Twinby's card buttons ({@code profileFeed-…}) are on screen, but
     * no "Name, age" header — a profile that hides its age, for one. The model has said it is not an ad, or was not
     * asked. Without a profile there is nothing to score, so in auto mode the card is skipped with a left swipe,
     * once per {@link #UNREADABLE_RETRY_MS} while it stays on screen.
     */
    public List<DeviceAction> skipUnreadable(Screen screen) {
        if (!screen.request().autoSwipe() || !policy.canAutoSwipe()) {
            return List.of();
        }
        int signature = screen.lines().hashCode();
        log.info("Feed card without a readable \"Name, age\" header (age hidden?): swiping left to skip it");
        return List.of(DeviceAction.gesture(DeviceAction.Type.SWIPE_LEFT, policy.nextActionDelayMs(),
                "unreadable:" + signature + ":" + clock.millis() / UNREADABLE_RETRY_MS));
    }

    /** Whether the screen shows a feed card: Twinby's buttons on it are named "profileFeed-…". */
    public static boolean isFeedCard(Screen screen) {
        return screen.lines().stream().anyMatch(line -> StringUtils.startsWithIgnoreCase(line, "profileFeed-"));
    }

    /**
     * The profile on screen was swiped at least {@link #STUCK_MS} ago and is still there. Read-only: nothing is saved.
     * With an ad card next to it, the ad was the card on top and took the swipe.
     */
    public boolean swipeDidNotTake(Screen screen) {
        Optional<ProfileCard> card = extractor.extract(screen);
        Sent last = card.flatMap(this::stored)
                .flatMap(decisions::findFirstByProfileOrderByCreatedAtDesc)
                .filter(Decision::isExecuted)
                .map(d -> sent.getIfPresent(d.getId()))
                .orElse(null);
        boolean stuck = last != null && clock.millis() - last.at() >= STUCK_MS;
        if (stuck) {
            log.info("{} is still on screen after its swipe, with an ad card next to it: the ad was on top, closing it",
                    card.get().name());
        }
        return stuck;
    }

    /**
     * The swipe for this card was sent, yet the card is still on screen: the gesture did not take (the card snapped
     * back, the swipe landed on an ad card that was on top of it, a pop-up was in the way). After {@link #STUCK_MS}
     * the same swipe is sent again; after {@link #MAX_RETRIES} quick retries the user is told once, and the swipe is
     * still sent again every {@link #SLOW_RETRY_MS} while the card stays. Giving up for good left the bot standing on
     * a profile whose swipes had all gone to an ad lying on top of it, once that ad was closed.
     */
    private List<DeviceAction> retryIfStuck(Profile profile, Decision decision, DeviceAction.Type gesture,
            String ref) {
        long now = clock.millis();
        // Swiped before a server restart: count from now.
        Sent last = sent.get(decision.getId(), id -> new Sent(now, 0));
        long wait = last.retries() < MAX_RETRIES ? STUCK_MS : SLOW_RETRY_MS;
        if (now - last.at() < wait) {
            return List.of();
        }
        int retry = last.retries() + 1;
        long delay = policy.nextActionDelayMs();
        sent.put(decision.getId(), new Sent(now + delay, retry));
        log.info("{} is still on screen {} s after the swipe: swiping {} again (retry {})", profile.getName(),
                (now - last.at()) / 1000, gesture == DeviceAction.Type.SWIPE_RIGHT ? "right" : "left", retry);
        DeviceAction swipe = DeviceAction.gesture(gesture, delay, ref + ":retry" + retry);
        if (retry != MAX_RETRIES + 1) {
            return List.of(swipe);
        }
        return List.of(swipe, DeviceAction.notify(ref + ":stuck", "Свайп не срабатывает",
                "Анкета " + profile.getName() + " остаётся на экране после " + retry
                        + " свайпов. Бот продолжает пробовать раз в минуту; посмотрите, что мешает."));
    }

    private static AiClient.Image screenshotOf(Screen screen) {
        String base64 = screen.request().screenshotBase64();
        if (base64 == null || base64.isBlank()) {
            return null;
        }
        String mime = screen.request().screenshotMime() == null ? "image/png" : screen.request().screenshotMime();
        return new AiClient.Image(mime, base64);
    }

    static String hintTitle(Profile profile, Decision decision) {
        String verdict = decision.getVerdict() == Verdict.LIKE ? "👍 Лайк" : "👎 Пропуск";
        return verdict + " · " + decision.getScore() + "% · " + profile.getName();
    }

    static String hintText(Decision decision) {
        StringBuilder sb = new StringBuilder(decision.getReasons() == null ? "" : decision.getReasons());
        if (decision.getRedFlags() != null && !decision.getRedFlags().isBlank()) {
            sb.append("\n⚠ ").append(decision.getRedFlags().replace("\n", "\n⚠ "));
        }
        return sb.toString().strip();
    }
}
