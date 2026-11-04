package io.github.michael1297.twinbybot.ai;

import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.michael1297.twinbybot.config.BotProperties;

/**
 * Thin wrapper over the Chat Completions API with Structured Outputs (strict JSON schema),
 * so every answer parses into a known shape.
 */
@Component
public class OpenAiClient {

    /** One part of a multimodal user message. */
    public sealed interface Part permits Text, Image {
    }

    public record Text(String text) implements Part {
    }

    public record Image(String mime, String base64) implements Part {
    }

    private final BotProperties.OpenAi props;
    private final ObjectMapper mapper;
    private final RestClient restClient;

    public OpenAiClient(BotProperties properties, ObjectMapper mapper, RestClient.Builder builder) {
        this.props = properties.openai();
        this.mapper = mapper;
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(props.timeout()).build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(props.timeout());
        this.restClient = builder
                .baseUrl(props.baseUrl())
                .requestFactory(requestFactory)
                .build();
    }

    public boolean isConfigured() {
        return props.apiKey() != null && !props.apiKey().isBlank();
    }

    public String model() {
        return props.model();
    }

    /**
     * @param schema JSON schema of the expected answer; strict mode requires every property to be listed
     *               in {@code required} and {@code additionalProperties: false}
     */
    public JsonNode completeJson(String systemPrompt, List<Part> userParts, String schemaName,
            Map<String, Object> schema) {
        if (!isConfigured()) {
            throw new OpenAiException("OPENAI_API_KEY is not set");
        }
        Map<String, Object> body = Map.of(
                "model", props.model(),
                "messages", List.of(
                        Map.of("role", "system", "content", systemPrompt),
                        Map.of("role", "user", "content", toContent(userParts))),
                "response_format", Map.of(
                        "type", "json_schema",
                        "json_schema", Map.of("name", schemaName, "strict", true, "schema", schema)));

        JsonNode response;
        try {
            response = restClient.post()
                    .uri("/chat/completions")
                    .header("Authorization", "Bearer " + props.apiKey())
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientException e) {
            throw new OpenAiException("OpenAI request failed: " + e.getMessage(), e);
        }

        JsonNode message = response == null ? null : response.path("choices").path(0).path("message");
        if (message == null || message.isMissingNode()) {
            throw new OpenAiException("OpenAI returned no choices");
        }
        if (message.hasNonNull("refusal")) {
            throw new OpenAiException("OpenAI refused: " + message.get("refusal").asText());
        }
        try {
            return mapper.readTree(message.path("content").asText());
        } catch (JsonProcessingException e) {
            throw new OpenAiException("OpenAI returned invalid JSON", e);
        }
    }

    private static List<Map<String, Object>> toContent(List<Part> parts) {
        List<Map<String, Object>> content = new ArrayList<>();
        for (Part part : parts) {
            if (part instanceof Text text) {
                content.add(Map.of("type", "text", "text", text.text()));
            } else if (part instanceof Image image) {
                content.add(Map.of("type", "image_url", "image_url",
                        Map.of("url", "data:" + image.mime() + ";base64," + image.base64(), "detail", "low")));
            }
        }
        return content;
    }

    public static class OpenAiException extends RuntimeException {

        public OpenAiException(String message) {
            super(message);
        }

        public OpenAiException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
