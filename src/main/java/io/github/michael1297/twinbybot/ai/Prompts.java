package io.github.michael1297.twinbybot.ai;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.springframework.core.io.ClassPathResource;

/** Prompt templates from {@code resources/prompts}; placeholders look like {@code {name}}. */
final class Prompts {

    private Prompts() {
    }

    static String render(String file, Map<String, String> values) {
        String template;
        try {
            template = new ClassPathResource("prompts/" + file).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Missing prompt " + file, e);
        }
        for (Map.Entry<String, String> entry : values.entrySet()) {
            template = template.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        return template;
    }
}
