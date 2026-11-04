package io.github.michael1297.twinbybot.ai;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import io.github.michael1297.twinbybot.config.BotProperties;
import io.github.michael1297.twinbybot.profile.Decision;
import io.github.michael1297.twinbybot.profile.ProfileCard;
import io.github.michael1297.twinbybot.profile.Verdict;

/** Cheap hard rules first, then the model. */
@Component
public class ProfileScorer {

    /** The model's answer; described to the model as a JSON schema. */
    public record Answer(
            @JsonPropertyDescription("LIKE or SKIP") String verdict,
            @JsonPropertyDescription("How well the profile matches the criteria, 0-100") int score,
            @JsonPropertyDescription("1-3 short reasons in Russian") List<String> reasons,
            @JsonPropertyDescription("Signs of fake, spam, ads, minors; empty if none") List<String> redFlags) {
    }

    private final AiClient ai;
    private final BotProperties.Scoring props;
    private final boolean sendImages;

    public ProfileScorer(AiClient ai, BotProperties properties) {
        this.ai = ai;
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
        Answer answer = ai.complete(system, describe(card), images, Answer.class);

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
        return null;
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
