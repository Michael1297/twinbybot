package io.github.michael1297.twinbybot.ai;

import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import io.github.michael1297.twinbybot.screen.Screen;

/**
 * Asks the model whether an unrecognised screen is an ad, for screens the rules could not place but that have a
 * close-like button in the top-right corner. Answers are cached per screen text, so one ad costs one request.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class AdDetector {

    public record Answer(
            @JsonPropertyDescription("True only if the screen is an advertisement") boolean isAd,
            @JsonPropertyDescription("Short reason") String reason) {
    }

    private static final int MAX_LINES = 60;
    private static final int CACHE_SIZE = 200;

    private final AiClient ai;
    @Value("${twinby.ads.ai-check:true}")
    private final boolean enabled;
    private final Cache<Integer, Boolean> cache = Caffeine.newBuilder().maximumSize(CACHE_SIZE).build();

    public boolean isAd(Screen screen) {
        if (!enabled || !ai.isConfigured()) {
            return false;
        }
        int key = Objects.hash(screen.lines(), screen.request().activity());
        Boolean known = cache.getIfPresent(key);
        if (known != null) {
            return known;
        }
        boolean isAd;
        try {
            Answer answer = ai.complete(Prompts.render("ad-check.md", Map.of()), describe(screen), List.of(),
                    Answer.class);
            isAd = answer.isAd();
            log.info("AI ad check: {} ({})", isAd, answer.reason());
        } catch (AiClient.AiException e) {
            log.warn("AI ad check failed: {}", e.getMessage());
            return false;
        }
        cache.put(key, isAd);
        return isAd;
    }

    private static String describe(Screen screen) {
        StringBuilder sb = new StringBuilder();
        if (screen.request().activity() != null) {
            sb.append("Окно: ").append(screen.request().activity()).append('\n');
        }
        sb.append("Текст на экране:\n");
        List<String> lines = screen.lines();
        lines.stream().limit(MAX_LINES).forEach(line -> sb.append(line).append('\n'));
        if (lines.size() > MAX_LINES) {
            sb.append("… ещё ").append(lines.size() - MAX_LINES).append(" строк\n");
        }
        return sb.toString();
    }
}
