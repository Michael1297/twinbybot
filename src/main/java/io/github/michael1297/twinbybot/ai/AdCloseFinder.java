package io.github.michael1297.twinbybot.ai;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import io.github.michael1297.twinbybot.config.BotProperties;
import io.github.michael1297.twinbybot.device.UiNode;
import io.github.michael1297.twinbybot.screen.Screen;

/**
 * Asks the model which node closes an ad, for ads where the layout rules found no close button (the cross is often
 * an unlabelled image). The model gets the nodes as a numbered list with bounds, and the screenshot when screenshots
 * may be sent. Answers are cached per ad, so one ad costs one request.
 */
@Component
public class AdCloseFinder {

    public record Answer(
            @JsonPropertyDescription("Number of the element that closes the ad, or -1 if there is none") int closeIndex,
            @JsonPropertyDescription("Short reason") String reason) {
    }

    private static final Logger log = LoggerFactory.getLogger(AdCloseFinder.class);
    private static final int CACHE_SIZE = 100;

    private final AiClient ai;
    private final boolean enabled;
    private final boolean sendImages;
    private final Map<Integer, Integer> cache = new LinkedHashMap<>(CACHE_SIZE, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, Integer> eldest) {
            return size() > CACHE_SIZE;
        }
    };

    public AdCloseFinder(AiClient ai, BotProperties properties,
            @Value("${twinby.ads.ai-check:true}") boolean enabled) {
        this.ai = ai;
        this.enabled = enabled;
        this.sendImages = properties.ai().sendImages();
    }

    /**
     * @param candidates indexes of the screen's nodes the model may choose from
     * @return the index of the node to tap, one of {@code candidates}
     */
    public OptionalInt find(Screen screen, List<Integer> candidates) {
        if (!enabled || !ai.isConfigured() || candidates.isEmpty()) {
            return OptionalInt.empty();
        }
        List<UiNode> nodes = screen.nodes();
        StringBuilder list = new StringBuilder();
        List<Object> key = new ArrayList<>();
        for (int i = 0; i < candidates.size(); i++) {
            UiNode node = nodes.get(candidates.get(i));
            UiNode.Bounds b = node.bounds();
            String className = node.className() == null ? "" : node.className()
                    .substring(node.className().lastIndexOf('.') + 1);
            String label = node.label().replace('\n', ' ').strip();
            list.append(i).append(". ").append(className.isEmpty() ? "View" : className)
                    .append(label.isEmpty() ? " (без подписи)" : " «" + label + "»")
                    .append(" [").append(b.left()).append(", ").append(b.top()).append(", ")
                    .append(b.right()).append(", ").append(b.bottom()).append("]")
                    .append(node.clickable() ? " нажимается" : "").append('\n');
            key.add(label);
            key.add(b);
        }
        int cacheKey = key.hashCode();
        Integer known;
        synchronized (cache) {
            known = cache.get(cacheKey);
        }
        if (known == null) {
            known = ask(screen, list.toString(), candidates.size());
            if (known == null) {
                return OptionalInt.empty();
            }
            synchronized (cache) {
                cache.put(cacheKey, known);
            }
        }
        return known < 0 ? OptionalInt.empty() : OptionalInt.of(candidates.get(known));
    }

    /** The chosen position in the list, -1 for none, or null when the request failed (not cached). */
    private Integer ask(Screen screen, String list, int size) {
        String user = "Экран " + screen.width() + "×" + screen.height() + " px"
                + (screen.request().activity() == null ? "" : ", окно " + screen.request().activity())
                + ".\nЭлементы:\n" + list;
        String base64 = screen.request().screenshotBase64();
        List<AiClient.Image> images = sendImages && base64 != null && !base64.isBlank()
                ? List.of(new AiClient.Image(screen.request().screenshotMime() == null ? "image/png"
                        : screen.request().screenshotMime(), base64))
                : List.of();
        try {
            Answer answer = ai.complete(Prompts.render("ad-close.md", Map.of()), user, images, Answer.class);
            int index = answer.closeIndex() >= 0 && answer.closeIndex() < size ? answer.closeIndex() : -1;
            log.info("AI ad close button: {} ({})", index, answer.reason());
            return index;
        } catch (AiClient.AiException e) {
            log.warn("AI ad close button search failed: {}", e.getMessage());
            return null;
        }
    }
}
