package io.github.michael1297.twinbybot.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.core.io.Resource;

@ConfigurationProperties("twinby")
public record BotProperties(
        String deviceToken,
        Ai ai,
        Scoring scoring,
        Conversation conversation) {

    /**
     * Provider, keys and models live under {@code spring.ai.*} (Spring AI); these are TwinbyBot's own switches.
     *
     * @param sendImages pass screenshots to the model; turn on only for providers with vision (not DeepSeek)
     * @param chatModel    model for chat drafts (openers and replies), e.g. a stronger one than for scoring; a model
     *                     of the chat provider. Empty means that provider's default model.
     * @param chatProvider provider for chat drafts (openai, anthropic, deepseek, gigachat, cursor) with its own
     *                     spring.ai.&lt;provider&gt;.* key and settings. Empty means the main provider.
     */
    public record Ai(
            @DefaultValue("false") boolean sendImages,
            @DefaultValue("") String chatModel,
            @DefaultValue("") String chatProvider) {
    }

    public record Scoring(
            @DefaultValue("75") int likeThreshold,
            @DefaultValue("18") int minAge,
            @DefaultValue("99") int maxAge,
            @DefaultValue("classpath:prompts/stop-words.txt") Resource stopWords,
            @DefaultValue("classpath:prompts/criteria.md") Resource criteria,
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
            @DefaultValue("classpath:prompts/persona.md") Resource persona,
            @DefaultValue("20") int historyLimit) {
    }
}
