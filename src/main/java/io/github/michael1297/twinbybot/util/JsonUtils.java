package io.github.michael1297.twinbybot.util;

import java.util.regex.Pattern;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.json.JsonReadFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;

import lombok.experimental.UtilityClass;
import net.razorvine.serpent.Parser;

/**
 * Getting a JSON object out of a model's answer: the object itself from the text around it, and strict JSON from
 * the near-JSON some models write (a Python dict).
 */
@UtilityClass
public class JsonUtils {

    private static final Pattern OPENING_FENCE = Pattern.compile("^```[\\p{Alnum}_-]*");

    private static final ObjectMapper STRICT = new ObjectMapper();
    /** Single-quoted strings mixed with JSON's own true/false/null, a comma before a closing bracket. */
    private static final ObjectMapper LENIENT = JsonMapper.builder()
            .enable(JsonReadFeature.ALLOW_SINGLE_QUOTES)
            .enable(JsonReadFeature.ALLOW_TRAILING_COMMA)
            .build();

    /**
     * The JSON object in a model's answer, or null when there is none. Models wrap it in a code fence or add a line
     * of text around it. GigaChat may put the brace on the fence line ("```{" or "```json {"), and Spring AI's own
     * cleaner then drops that whole line with the brace in it: the fence is cut here first, and an object whose
     * opening brace went missing anyway ({@code "facts": {...}}) gets it back.
     */
    public static String jsonObject(String text) {
        String t = OPENING_FENCE.matcher(text.strip()).replaceFirst("").strip();
        if (t.endsWith("```")) {
            t = t.substring(0, t.length() - 3).strip();
        }
        if (t.startsWith("\"") || t.startsWith("'")) {
            t = "{" + t;
            // Lost the closing brace as well: add the ones still open.
            t = t + "}".repeat(Math.max(0, openBraces(t)));
        }
        int start = t.indexOf('{');
        int end = t.lastIndexOf('}');
        return start < 0 || end <= start ? null : t.substring(start, end + 1);
    }

    /**
     * The object as strict JSON. Some models (seen with GigaChat) print a Python dict instead:
     * {@code {'score': 85, 'heightCm': None}}. That is read as a Python literal by Serpent (what Python's
     * {@code ast.literal_eval} accepts: quotes of either kind, None/True/False, trailing commas) and written back as
     * JSON; a mix of single quotes and JSON's true/null is left to Jackson's lenient reader. Anything else is
     * returned as it is, for the caller's parser to reject.
     */
    public static String strictJson(String json) {
        try {
            STRICT.readTree(json);
            return json;
        } catch (JsonProcessingException notJson) {
            // a Python literal, or a mix
        }
        try {
            return STRICT.writeValueAsString(new Parser().parse(json).getData());
        } catch (RuntimeException | JsonProcessingException notPython) {
            // not a Python literal either
        }
        try {
            return LENIENT.readTree(json).toString();
        } catch (JsonProcessingException notLenientJson) {
            return json;
        }
    }

    /** Braces opened and not closed, outside quoted strings (double or single quotes). */
    private static int openBraces(String json) {
        int depth = 0;
        char quote = 0;
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (quote != 0) {
                if (c == '\\') {
                    i++;
                } else if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
            }
        }
        return depth;
    }
}
