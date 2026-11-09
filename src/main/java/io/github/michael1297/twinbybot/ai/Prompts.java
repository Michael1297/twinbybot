package io.github.michael1297.twinbybot.ai;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.core.io.ClassPathResource;

/** Prompt templates from {@code resources/prompts}, rendered by Spring AI; placeholders look like {@code {name}}. */
final class Prompts {

    private Prompts() {
    }

    static String render(String file, Map<String, String> values) {
        // Read here as UTF-8: PromptTemplate.resource(...) reads with the platform charset (windows-1252 on Windows).
        String template;
        try {
            template = new ClassPathResource("prompts/" + file).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Missing prompt " + file, e);
        }
        return PromptTemplate.builder().template(template).variables(Map.copyOf(values)).build().render();
    }
}
