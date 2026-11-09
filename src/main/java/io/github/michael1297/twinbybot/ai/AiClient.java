package io.github.michael1297.twinbybot.ai;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.content.Media;
import org.springframework.ai.converter.BeanOutputConverter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Component;
import org.springframework.util.MimeTypeUtils;

/**
 * Provider-neutral access to the chat model through Spring AI. Which provider answers (OpenAI, Anthropic,
 * DeepSeek, or anything OpenAI-compatible) is decided by {@code spring.ai.model.chat}; this class only sends
 * a system prompt and a user message and maps the JSON answer onto a record.
 * <p>
 * Requests go one at a time: OpenRouter reserves the price of every request in flight against the balance, and
 * parallel requests fail with HTTP 402 "in_flight_budget_exhausted" when the balance is low. After the provider
 * refuses for money or rate (HTTP 402 / 429) no request is sent until the pause is over, so a drained balance costs
 * one failed request per pause instead of one per profile.
 */
@Component
public class AiClient {

    /** Placeholder for unset keys in application.yml, so the app starts and reports "not configured". */
    static final String KEY_NOT_SET = "not-set";

    public record Image(String mime, String base64) {
    }

    public static class AiException extends RuntimeException {

        public AiException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /**
     * The model answered in prose instead of JSON: a refusal, such as GigaChat's stock reply on topics its filter
     * blocks ("Генеративные языковые модели не обладают собственным мнением…"). Asking again gets the same answer.
     */
    public static class AiRefusal extends AiException {

        private final String answer;

        public AiRefusal(String message, String answer) {
            super(message, null);
            this.answer = answer;
        }

        /** What the model wrote instead of JSON. */
        public String answer() {
            return answer;
        }
    }

    private static final Logger log = LoggerFactory.getLogger(AiClient.class);
    private static final Pattern RETRY_AFTER = Pattern.compile("\"Retry-After\"\\s*:\\s*\"?(\\d+)");
    /** Out of credits: the balance does not come back by itself, look again after this long. */
    private static final Duration NO_CREDITS_PAUSE = Duration.ofMinutes(10);
    private static final Duration RATE_LIMIT_PAUSE = Duration.ofMinutes(1);
    /** Longest wait for the request before this one; the phone gives up on its observation after about as long. */
    private static final long QUEUE_WAIT_SECONDS = 90;

    private final ChatModel chatModel;
    private final Environment env;
    private final Clock clock;
    private final Semaphore oneAtATime = new Semaphore(1, true);

    private volatile Instant pausedUntil;
    private volatile String pauseReason;

    public AiClient(ChatModel chatModel, Environment env, Clock clock) {
        this.chatModel = chatModel;
        this.env = env;
        this.clock = clock;
    }

    /** Why requests are held back and until when, while the provider refused for money or rate. */
    public Optional<String> pause() {
        Instant until = pausedUntil;
        if (until == null || !until.isAfter(clock.instant())) {
            return Optional.empty();
        }
        return Optional.of("ИИ на паузе до " + LocalTime.ofInstant(until, clock.getZone())
                .format(DateTimeFormatter.ofPattern("HH:mm")) + ": " + pauseReason);
    }

    public String provider() {
        return env.getProperty("spring.ai.model.chat", "openai");
    }

    public String model() {
        return env.getProperty("spring.ai." + provider() + ".chat.options.model", "");
    }

    /** Model used for chat drafts: twinby.ai.chat-model, or the default model when that is not set. */
    public String chatModel() {
        String chat = env.getProperty("twinby.ai.chat-model", "");
        return chat.isBlank() ? model() : chat.strip();
    }

    public boolean isConfigured() {
        String key = env.getProperty(keyProperty(provider()), "");
        return !key.isBlank() && !KEY_NOT_SET.equals(key);
    }

    /** Where the provider's key lives: GigaChat keeps its "Authorization key" under auth.bearer. */
    static String keyProperty(String provider) {
        return "gigachat".equalsIgnoreCase(provider) ? "spring.ai.gigachat.auth.bearer.api-key"
                : "spring.ai." + provider + ".api-key";
    }

    /**
     * @param images screenshots to attach; pass an empty list for providers without vision
     * @param type   record the JSON answer is mapped onto; its shape is described to the model as a JSON schema
     */
    public <T> T complete(String systemPrompt, String userText, List<Image> images, Class<T> type) {
        return complete(systemPrompt, userText, images, type, null);
    }

    /**
     * @param model model to use for this request instead of the provider's default (same provider and key);
     *              null or blank keeps the default. All other options still come from the provider's settings.
     */
    public <T> T complete(String systemPrompt, String userText, List<Image> images, Class<T> type, String model) {
        BeanOutputConverter<T> converter = new BeanOutputConverter<>(type);
        UserMessage user = UserMessage.builder()
                .text(userText + "\n\n" + converter.getFormat())
                .media(toMedia(images))
                .build();
        List<Message> messages = List.of(new SystemMessage(systemPrompt), user);
        Prompt prompt = model == null || model.isBlank()
                ? new Prompt(messages)
                : new Prompt(messages, ChatOptions.builder().model(model.strip()).build());
        ChatResponse response = call(prompt);
        String text = answerText(response);
        if (text == null) {
            throw new AiException(provider() + " returned no text", null);
        }
        String json = jsonObject(text);
        if (json == null) {
            String answer = text.strip().replaceAll("\\s+", " ");
            log.warn("{} answered without JSON (a refusal?): {}", provider(), answer);
            throw new AiRefusal(provider() + " answered without JSON: " + answer, answer);
        }
        try {
            return converter.convert(json);
        } catch (RuntimeException e) {
            throw new AiException(provider() + " returned JSON that does not match " + type.getSimpleName(), e);
        }
    }

    private static final Pattern OPENING_FENCE = Pattern.compile("^```[\\p{Alnum}_-]*");

    /**
     * The JSON object in the model's answer, or null when there is none. Models wrap it in a code fence or add a line
     * of text around it. GigaChat may put the brace on the fence line ("```{" or "```json {"), and Spring AI's own
     * cleaner then drops that whole line with the brace in it: the fence is cut here first, and an object whose
     * opening brace went missing anyway ({@code "facts": {...}}) gets it back.
     */
    static String jsonObject(String text) {
        String t = OPENING_FENCE.matcher(text.strip()).replaceFirst("").strip();
        if (t.endsWith("```")) {
            t = t.substring(0, t.length() - 3).strip();
        }
        if (t.startsWith("\"")) {
            t = "{" + t;
            // Lost the closing brace as well: add the ones still open.
            t = t + "}".repeat(Math.max(0, openBraces(t)));
        }
        int start = t.indexOf('{');
        int end = t.lastIndexOf('}');
        return start < 0 || end <= start ? null : t.substring(start, end + 1);
    }

    /** Braces opened and not closed, outside JSON strings. */
    private static int openBraces(String json) {
        int depth = 0;
        boolean inString = false;
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (inString) {
                if (c == '\\') {
                    i++;
                } else if (c == '"') {
                    inString = false;
                }
            } else if (c == '"') {
                inString = true;
            } else if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
            }
        }
        return depth;
    }

    private ChatResponse call(Prompt prompt) {
        Optional<String> paused = pause();
        if (paused.isPresent()) {
            throw new AiException(paused.get(), null);
        }
        try {
            if (!oneAtATime.tryAcquire(QUEUE_WAIT_SECONDS, TimeUnit.SECONDS)) {
                throw new AiException("ИИ занят предыдущим запросом дольше " + QUEUE_WAIT_SECONDS + " с", null);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AiException("interrupted while waiting for the previous AI request", e);
        }
        try {
            // Checked again: the request before this one may have just hit the limit.
            paused = pause();
            if (paused.isPresent()) {
                throw new AiException(paused.get(), null);
            }
            return chatModel.call(prompt);
        } catch (AiException e) {
            throw e;
        } catch (RuntimeException e) {
            pauseOnRefusal(String.valueOf(e.getMessage()));
            throw new AiException(provider() + " request failed: " + e.getMessage(), e);
        } finally {
            oneAtATime.release();
        }
    }

    /** HTTP 402 (no credits, in-flight budget) or 429 (rate limit): hold requests back for Retry-After or a default. */
    void pauseOnRefusal(String message) {
        boolean noMoney = message.contains("HTTP 402");
        if (!noMoney && !message.contains("HTTP 429")) {
            return;
        }
        Matcher retryAfter = RETRY_AFTER.matcher(message);
        Duration pause = retryAfter.find() ? Duration.ofSeconds(Long.parseLong(retryAfter.group(1)))
                : noMoney ? NO_CREDITS_PAUSE : RATE_LIMIT_PAUSE;
        String reason = message.contains("in_flight_budget") ? "OpenRouter: слишком много запросов на остаток баланса"
                : noMoney ? "у провайдера закончились кредиты (HTTP 402), пополните баланс"
                : "лимит запросов провайдера (HTTP 429)";
        pauseReason = reason;
        pausedUntil = clock.instant().plus(pause);
        log.warn("AI requests paused for {} s: {}", pause.toSeconds(), reason);
    }

    /**
     * The last non-empty text generation. Reasoning models (e.g. Claude with adaptive thinking) return
     * thinking blocks as separate generations, often with empty text; those are skipped.
     */
    static String answerText(ChatResponse response) {
        if (response == null) {
            return null;
        }
        String text = null;
        for (Generation generation : response.getResults()) {
            AssistantMessage output = generation.getOutput();
            if (output == null || isThinking(output.getMetadata())) {
                continue;
            }
            String candidate = output.getText();
            if (candidate != null && !candidate.isBlank()) {
                text = candidate;
            }
        }
        return text;
    }

    private static boolean isThinking(Map<String, Object> metadata) {
        return metadata != null && (Boolean.TRUE.equals(metadata.get("thinking")) || metadata.containsKey("signature"));
    }

    private static List<Media> toMedia(List<Image> images) {
        List<Media> media = new ArrayList<>();
        for (Image image : images) {
            byte[] bytes = Base64.getDecoder().decode(image.base64());
            media.add(new Media(MimeTypeUtils.parseMimeType(image.mime()), new ByteArrayResource(bytes)));
        }
        return media;
    }
}
