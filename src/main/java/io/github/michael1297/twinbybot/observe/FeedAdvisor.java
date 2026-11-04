package io.github.michael1297.twinbybot.observe;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import io.github.michael1297.twinbybot.ai.OpenAiClient;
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
public class FeedAdvisor {

    private static final Logger log = LoggerFactory.getLogger(FeedAdvisor.class);

    private final ProfileExtractor extractor;
    private final ProfileRepository profiles;
    private final DecisionRepository decisions;
    private final ProfileScorer scorer;
    private final PolicyEngine policy;
    private final Clock clock;

    public FeedAdvisor(ProfileExtractor extractor, ProfileRepository profiles, DecisionRepository decisions,
            ProfileScorer scorer, PolicyEngine policy, Clock clock) {
        this.extractor = extractor;
        this.profiles = profiles;
        this.decisions = decisions;
        this.scorer = scorer;
        this.policy = policy;
        this.clock = clock;
    }

    public List<DeviceAction> advise(Screen screen) {
        Optional<ProfileCard> card = extractor.extract(screen);
        if (card.isEmpty()) {
            return List.of();
        }
        Profile profile = profiles.findByFingerprint(card.get().fingerprint())
                .orElseGet(() -> profiles.save(new Profile(card.get(), clock.instant())));

        Decision decision = decisions.findFirstByProfileOrderByCreatedAtDesc(profile).orElse(null);
        if (decision == null) {
            ProfileScore score;
            try {
                score = scorer.score(card.get(), screenshotOf(screen));
            } catch (OpenAiClient.OpenAiException e) {
                log.warn("Scoring failed for {}: {}", profile.getName(), e.getMessage());
                return List.of(DeviceAction.notify("ai-error", "ИИ недоступен", e.getMessage()));
            }
            decision = decisions.save(new Decision(profile, score.verdict(), score.score(),
                    String.join("\n", score.reasons()), String.join("\n", score.redFlags()), score.source(),
                    clock.instant()));
        }

        String ref = "decision:" + decision.getId();
        if (decision.isExecuted()) {
            // Swipe already sent for this card; wait for the next one instead of swiping twice.
            return List.of();
        }
        if (screen.request().autoSwipe() && policy.canAutoSwipe()) {
            decision.markExecuted();
            decisions.save(decision);
            DeviceAction.Type gesture = decision.getVerdict() == Verdict.LIKE
                    ? DeviceAction.Type.SWIPE_RIGHT : DeviceAction.Type.SWIPE_LEFT;
            return List.of(DeviceAction.gesture(gesture, policy.nextActionDelayMs(), ref));
        }
        return List.of(DeviceAction.notify(ref, hintTitle(profile, decision), hintText(decision)));
    }

    private static OpenAiClient.Image screenshotOf(Screen screen) {
        String base64 = screen.request().screenshotBase64();
        if (base64 == null || base64.isBlank()) {
            return null;
        }
        String mime = screen.request().screenshotMime() == null ? "image/png" : screen.request().screenshotMime();
        return new OpenAiClient.Image(mime, base64);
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
