package io.github.michael1297.twinbybot.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;

import io.github.michael1297.twinbybot.config.BotProperties;
import io.github.michael1297.twinbybot.profile.Decision;
import io.github.michael1297.twinbybot.profile.ProfileCard;
import io.github.michael1297.twinbybot.profile.Verdict;

/** Cheap hard rules first, then the model. */
@Component
public class ProfileScorer {

    private static final Map<String, Object> SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of(
                    "verdict", Map.of("type", "string", "enum", List.of("LIKE", "SKIP")),
                    "score", Map.of("type", "integer"),
                    "reasons", Map.of("type", "array", "items", Map.of("type", "string")),
                    "redFlags", Map.of("type", "array", "items", Map.of("type", "string"))),
            "required", List.of("verdict", "score", "reasons", "redFlags"),
            "additionalProperties", false);

    private final OpenAiClient openAi;
    private final BotProperties.Scoring props;

    public ProfileScorer(OpenAiClient openAi, BotProperties properties) {
        this.openAi = openAi;
        this.props = properties.scoring();
    }

    public ProfileScore score(ProfileCard card, OpenAiClient.Image screenshot) {
        ProfileScore byRules = applyRules(card);
        if (byRules != null) {
            return byRules;
        }

        List<OpenAiClient.Part> parts = new ArrayList<>();
        parts.add(new OpenAiClient.Text(describe(card)));
        if (screenshot != null) {
            parts.add(screenshot);
        }
        String system = Prompts.render("profile-scoring.md", Map.of("criteria", props.criteria()));
        JsonNode answer = openAi.completeJson(system, parts, "profile_score", SCHEMA);

        int score = Math.max(0, Math.min(100, answer.path("score").asInt()));
        Verdict verdict = Verdict.valueOf(answer.path("verdict").asText("SKIP"));
        List<String> redFlags = strings(answer.path("redFlags"));
        // The threshold and red flags are ours, not the model's call.
        if (verdict == Verdict.LIKE && (score < props.likeThreshold() || !redFlags.isEmpty())) {
            verdict = Verdict.SKIP;
        }
        return new ProfileScore(verdict, score, strings(answer.path("reasons")), redFlags, Decision.Source.MODEL);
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

    private static List<String> strings(JsonNode array) {
        List<String> out = new ArrayList<>();
        array.forEach(node -> out.add(node.asText()));
        return out;
    }
}
