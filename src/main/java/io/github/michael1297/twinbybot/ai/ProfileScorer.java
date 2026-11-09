package io.github.michael1297.twinbybot.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import io.github.michael1297.twinbybot.config.BotProperties;
import io.github.michael1297.twinbybot.profile.Decision;
import io.github.michael1297.twinbybot.profile.ProfileCard;
import io.github.michael1297.twinbybot.profile.Verdict;

/** Cheap hard rules first, then the model; filters on profile fields apply to what the model read. */
@Component
public class ProfileScorer {

    /** The model's answer; described to the model as a JSON schema. */
    public record Answer(
            @JsonPropertyDescription("LIKE or SKIP") String verdict,
            @JsonPropertyDescription("How well the profile matches the criteria, 0-100") int score,
            @JsonPropertyDescription("1-3 short reasons in Russian") List<String> reasons,
            @JsonPropertyDescription("Signs of fake, spam, ads, minors, several cities, Dubai; empty if none")
            List<String> redFlags,
            @JsonPropertyDescription("Profile fields as stated on the card; unknown when the card does not say")
            Facts facts) {
    }

    /** Twinby's profile fields as the model read them; values are fixed words so the server can filter on them. */
    public record Facts(
            @JsonPropertyDescription("yes | no | unknown") String children,
            @JsonPropertyDescription("yes | sometimes | no | unknown") String smoking,
            @JsonPropertyDescription("often | sometimes | no | unknown") String alcohol,
            @JsonPropertyDescription("Height in cm, or null if not stated") Integer heightCm,
            @JsonPropertyDescription("serious | casual | friendship | open | unknown") String lookingFor,
            @JsonPropertyDescription("higher | other | unknown") String education,
            @JsonPropertyDescription("Zodiac sign in Russian, empty if not stated") String zodiac,
            @JsonPropertyDescription("Cities mentioned anywhere on the card") List<String> cities) {

        static final Facts UNKNOWN = new Facts("unknown", "unknown", "unknown", null, "unknown", "unknown", "",
                List.of());
    }

    private final AiClient ai;
    private final BotProperties.Scoring props;
    private final ProfileFilters filters;
    private final boolean sendImages;

    public ProfileScorer(AiClient ai, ProfileFilters filters, BotProperties properties) {
        this.ai = ai;
        this.filters = filters;
        this.props = properties.scoring();
        this.sendImages = properties.ai().sendImages();
    }

    public ProfileScore score(ProfileCard card, AiClient.Image screenshot) {
        ProfileScore byRules = applyRules(card);
        if (byRules != null) {
            return byRules;
        }

        List<AiClient.Image> images = sendImages && screenshot != null ? List.of(screenshot) : List.of();
        String system = Prompts.render("profile-scoring.md", Map.of("criteria", props.criteria()));
        Answer answer;
        try {
            answer = ai.complete(system, describe(card), images, Answer.class);
        } catch (AiClient.AiRefusal e) {
            // The model's filter does not want to talk about this profile, and would say the same again on every
            // observation: skip it, so the feed moves on instead of asking forever.
            return new ProfileScore(Verdict.SKIP, 0,
                    List.of("ИИ отказался оценивать анкету: " + abbreviate(e.answer(), 200)), List.of(),
                    Decision.Source.REFUSED);
        }

        // Filters on the fields the model read: skip regardless of the score.
        Optional<String> filtered = filters.afterModel(answer.facts());
        if (filtered.isPresent()) {
            List<String> reasons = new ArrayList<>(List.of(filtered.get()));
            if (answer.reasons() != null) {
                reasons.addAll(answer.reasons());
            }
            return new ProfileScore(Verdict.SKIP, Math.max(0, Math.min(100, answer.score())), reasons,
                    answer.redFlags() == null ? List.of() : answer.redFlags(), Decision.Source.MODEL);
        }

        int score = Math.max(0, Math.min(100, answer.score()));
        Verdict verdict = "LIKE".equalsIgnoreCase(answer.verdict()) ? Verdict.LIKE : Verdict.SKIP;
        List<String> redFlags = answer.redFlags() == null ? List.of() : answer.redFlags();
        // The threshold and red flags are ours, not the model's call.
        if (verdict == Verdict.LIKE && (score < props.likeThreshold() || !redFlags.isEmpty())) {
            verdict = Verdict.SKIP;
        }
        List<String> reasons = answer.reasons() == null ? List.of() : answer.reasons();
        return new ProfileScore(verdict, score, reasons, redFlags, Decision.Source.MODEL);
    }

    ProfileScore applyRules(ProfileCard card) {
        if (card.age() != null && (card.age() < props.minAge() || card.age() > props.maxAge())) {
            return rule("Возраст " + card.age() + " вне диапазона " + props.minAge() + "–" + props.maxAge());
        }
        String bio = card.bio().toLowerCase(Locale.ROOT);
        for (String word : props.stopWords()) {
            if (!word.isBlank() && bio.contains(word.toLowerCase(Locale.ROOT))) {
                return rule("Стоп-слово в анкете: " + word);
            }
        }
        return filters.beforeModel(card).map(ProfileScorer::rule).orElse(null);
    }

    private static String abbreviate(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }

    private static ProfileScore rule(String reason) {
        return new ProfileScore(Verdict.SKIP, 0, List.of(reason), List.of(), Decision.Source.RULES);
    }

    private static String describe(ProfileCard card) {
        StringBuilder sb = new StringBuilder();
        sb.append("Имя: ").append(card.name()).append('\n');
        sb.append("Возраст: ").append(card.age() == null ? "не указан" : card.age()).append('\n');
        if (card.compatibility() != null) {
            sb.append("Совместимость по Twinby: ").append(card.compatibility()).append("%\n");
        }
        sb.append("Анкета:\n").append(card.bio().isBlank() ? "(пусто)" : card.bio());
        return sb.toString();
    }
}
