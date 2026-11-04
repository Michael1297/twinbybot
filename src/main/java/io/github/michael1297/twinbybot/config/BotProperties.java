package io.github.michael1297.twinbybot.config;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("twinby")
public record BotProperties(
        String deviceToken,
        OpenAi openai,
        Scoring scoring,
        Conversation conversation,
        Policy policy) {

    public record OpenAi(
            String apiKey,
            @DefaultValue("https://api.openai.com/v1") String baseUrl,
            @DefaultValue("gpt-4o-mini") String model,
            @DefaultValue("60s") Duration timeout) {
    }

    public record Scoring(
            @DefaultValue("75") int likeThreshold,
            @DefaultValue("18") int minAge,
            @DefaultValue("99") int maxAge,
            @DefaultValue List<String> stopWords,
            @DefaultValue("") String criteria) {
    }

    public record Conversation(
            @DefaultValue("") String persona,
            @DefaultValue("20") int historyLimit) {
    }

    public record Policy(
            @DefaultValue("false") boolean autoLike,
            @DefaultValue("30") int maxAutoLikesPerDay,
            @DefaultValue("4s") Duration minActionDelay,
            @DefaultValue("11s") Duration maxActionDelay) {
    }
}
