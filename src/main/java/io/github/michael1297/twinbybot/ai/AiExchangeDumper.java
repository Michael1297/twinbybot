package io.github.michael1297.twinbybot.ai;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;
import org.springframework.web.client.RestClient;

import net.greypanther.natsort.CaseInsensitiveSimpleNaturalComparator;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;

/**
 * Saves every raw HTTP exchange with the AI provider: the request body exactly as sent (system prompt, profile,
 * cache_control, images) and the response body as received (answer, usage with cached tokens). Hooks into the
 * RestClient that Spring AI's OpenAI, Anthropic, DeepSeek and GigaChat clients are built from; Cursor talks to its
 * bridge on its own and is not covered. Off by default; turn on with TWINBY_DUMP_AI=true. Files land in
 * $TWINBY_HOME/ai-dumps, newest {@value #KEEP} kept. Keys in headers are masked and GigaChat's token exchange is
 * skipped, but the bodies hold other people's profiles and chats: delete them when done.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "twinby.debug.dump-ai", havingValue = "true")
public class AiExchangeDumper implements RestClientCustomizer, ClientHttpRequestInterceptor {

    private static final int KEEP = 200;
    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");
    /** Headers that carry keys or tokens: written as "***". */
    private static final Set<String> SECRET_HEADERS = Set.of("authorization", "x-api-key", "api-key", "cookie",
            "set-cookie", "proxy-authorization");

    private final Path dir;
    private final ObjectMapper mapper;

    public AiExchangeDumper(@Value("${TWINBY_HOME:${user.home}/twinby-bot}") String home, ObjectMapper mapper) {
        this.dir = Path.of(home, "ai-dumps");
        this.mapper = mapper;
        log.warn("AI dumps are on: raw requests to the model and its answers are saved to {}", dir.toAbsolutePath());
    }

    @Override
    public void customize(RestClient.Builder builder) {
        builder.requestInterceptor(this);
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        // GigaChat's OAuth exchange: the response is an access token, nothing to learn from it.
        if (request.getURI().getPath().contains("oauth")) {
            return execution.execute(request, body);
        }
        long start = System.currentTimeMillis();
        Map<String, Object> dump = new LinkedHashMap<>();
        dump.put("method", request.getMethod().name());
        dump.put("uri", request.getURI().toString());
        dump.put("requestHeaders", masked(request.getHeaders()));
        dump.put("requestBody", json(body));
        ClientHttpResponse response;
        try {
            response = execution.execute(request, body);
        } catch (IOException e) {
            dump.put("error", e.toString());
            dump.put("millis", System.currentTimeMillis() - start);
            write(dump, "error");
            throw e;
        }
        byte[] answer = StreamUtils.copyToByteArray(response.getBody());
        dump.put("status", response.getStatusCode().value());
        dump.put("millis", System.currentTimeMillis() - start);
        dump.put("responseHeaders", masked(response.getHeaders()));
        dump.put("responseBody", json(answer));
        write(dump, String.valueOf(response.getStatusCode().value()));
        return new Buffered(response, answer);
    }

    private static Map<String, Object> masked(HttpHeaders headers) {
        Map<String, Object> out = new LinkedHashMap<>();
        headers.forEach((name, values) -> out.put(name,
                SECRET_HEADERS.contains(name.toLowerCase()) ? "***" : values.size() == 1 ? values.get(0) : values));
        return out;
    }

    /** The body as JSON when it is JSON, so the dump stays readable; as text otherwise. */
    private Object json(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        try {
            JsonNode node = mapper.readTree(bytes);
            if (node != null) {
                return node;
            }
        } catch (IOException e) {
            // not JSON: keep the text
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private synchronized void write(Map<String, Object> dump, String status) {
        try {
            Files.createDirectories(dir);
            Path file = dir.resolve(LocalDateTime.now().format(NAME) + "-" + status + ".json");
            mapper.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), dump);
            prune();
        } catch (IOException e) {
            log.warn("Cannot save AI dump to {}: {}", dir, e.getMessage());
        }
    }

    private void prune() throws IOException {
        List<Path> files;
        try (Stream<Path> stream = Files.list(dir)) {
            files = stream.filter(p -> p.toString().endsWith(".json"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString(),
                            CaseInsensitiveSimpleNaturalComparator.getInstance()))
                    .toList();
        }
        for (int i = 0; i < files.size() - KEEP; i++) {
            Files.deleteIfExists(files.get(i));
        }
    }

    /** The response with its body already read for the dump, handed on to Spring AI as if untouched. */
    private record Buffered(ClientHttpResponse response, byte[] body) implements ClientHttpResponse {

        @Override
        public HttpStatusCode getStatusCode() throws IOException {
            return response.getStatusCode();
        }

        @Override
        public String getStatusText() throws IOException {
            return response.getStatusText();
        }

        @Override
        public HttpHeaders getHeaders() {
            return response.getHeaders();
        }

        @Override
        public InputStream getBody() {
            return new ByteArrayInputStream(body);
        }

        @Override
        public void close() {
            response.close();
        }
    }
}
