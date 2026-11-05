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
     * @param chatModel  model for chat drafts (openers and replies), e.g. a stronger one than for scoring; same
     *                   provider as the rest. Empty means the provider's default model.
     */
    public record Ai(
            @DefaultValue("false") boolean sendImages,
            @DefaultValue("") String chatModel) {
    }

    public record Scoring(
            @DefaultValue("75") int likeThreshold,
            @DefaultValue("18") int minAge,
            @DefaultValue("99") int maxAge,
            @DefaultValue List<String> stopWords,
            @DefaultValue("") String criteria,
            @DefaultValue Filters filters) {
    }

    /**
     * Hard filters on Twinby's profile fields. The model reads the fields off the card (and screenshot); the server
     * applies these rules to what it read, so a filtered profile is skipped whatever the score.
     *
     * @param children      any | without (skip profiles with children) | with (only profiles with children)
     * @param smoking       any | non-smoker (skip smokers, including "sometimes")
     * @param alcohol       any | non-drinker (skip any drinking) | not-often (skip "often")
     * @param minHeight     cm, 0 = no limit
     * @param maxHeight     cm, 0 = no limit
     * @param lookingFor    any | serious (skip profiles looking only for casual dating or friendship)
     * @param education     any | higher (only higher education)
     * @param verifiedOnly  skip profiles without Twinby's verification mark
     * @param maxDistanceKm skip profiles farther than this (the "N км" on the card), 0 = no limit
     * @param zodiacExclude zodiac signs to skip, in Russian ("Скорпион")
     * @param unknown       pass | skip: what to do when the profile does not say (no children field, no height...)
     */
    public record Filters(
            @DefaultValue("any") String children,
            @DefaultValue("any") String smoking,
            @DefaultValue("any") String alcohol,
            @DefaultValue("0") int minHeight,
            @DefaultValue("0") int maxHeight,
            @DefaultValue("any") String lookingFor,
            @DefaultValue("any") String education,
            @DefaultValue("false") boolean verifiedOnly,
            @DefaultValue("0") int maxDistanceKm,
            @DefaultValue List<String> zodiacExclude,
            @DefaultValue("pass") String unknown) {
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
