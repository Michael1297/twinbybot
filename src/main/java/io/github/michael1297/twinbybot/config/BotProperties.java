package io.github.michael1297.twinbybot.config;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("twinby")
public record BotProperties(
        String deviceToken,
        Ai ai,
        Scoring scoring,
        Conversation conversation,
        Policy policy) {

    /**
     * Provider, keys and models live under {@code spring.ai.*} (Spring AI); these are TwinbyBot's own switches.
     *
     * @param sendImages pass screenshots to the model; turn on only for providers with vision (not DeepSeek)
     */
    public record Ai(
            @DefaultValue("false") boolean sendImages) {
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

    /** Auto-swipe itself is switched on and off in the Android app; the server only limits it. */
    public record Policy(
            @DefaultValue("30") int maxAutoLikesPerDay,
            @DefaultValue("4s") Duration minActionDelay,
            @DefaultValue("11s") Duration maxActionDelay) {
    }
}
