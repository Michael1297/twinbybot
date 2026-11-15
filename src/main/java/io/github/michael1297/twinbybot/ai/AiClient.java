package io.github.michael1297.twinbybot.ai;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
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
import org.springframework.core.env.Environment;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedCaseInsensitiveMap;
import org.springframework.util.MimeTypeUtils;

import jakarta.annotation.PostConstruct;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Provider-neutral access to the chat model through Spring AI. Which provider answers (OpenAI, Anthropic,
 * DeepSeek, or anything OpenAI-compatible) is decided by {@code spring.ai.model.chat}; chat drafts may go to another
 * provider ({@code twinby.ai.chat-provider}, built by {@link ChatProviders}). This class only sends a system prompt
 * and a user message and maps the JSON answer onto a record.
 * <p>
 * Requests go one at a time: OpenRouter reserves the price of every request in flight against the balance, and
 * parallel requests fail with HTTP 402 "in_flight_budget_exhausted" when the balance is low. After the provider
 * refuses for money or rate (HTTP 402 / 429) no request is sent until the pause is over, so a drained balance costs
 * one failed request per pause instead of one per profile.
 */
@Component
@Slf4j
@RequiredArgsConstructor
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

    private static final Pattern RETRY_AFTER = Pattern.compile("\"Retry-After\"\\s*:\\s*\"?(\\d+)");
    /** Out of credits: the balance does not come back by itself, look again after this long. */
    private static final Duration NO_CREDITS_PAUSE = Duration.ofMinutes(10);
    private static final Duration RATE_LIMIT_PAUSE = Duration.ofMinutes(1);
    /** Longest wait for the request before this one; the phone gives up on its observation after about as long. */
    private static final long QUEUE_WAIT_SECONDS = 90;

    /** The main provider's model (spring.ai.model.chat): profiles, screens, ads, and chat drafts unless told apart. */
    private final ChatModel chatModel;
    private final ChatProviders chatProviders;
    private final Environment env;
    private final Clock clock;
    private final Semaphore oneAtATime = new Semaphore(1, true);
    /** Provider (as typed in AI_PROVIDER / AI_CHAT_PROVIDER) -> until when and why its requests are held back. */
    private final Map<String, Pause> pauses = Collections.synchronizedMap(new LinkedCaseInsensitiveMap<>());

    private record Pause(Instant until, String reason) {
    }

    /**
     * Why requests are held back and until when, while a provider refused for money or rate: the main provider's,
     * and the chat provider's when drafts go to another one.
     */
    public Optional<String> pause() {
        List<String> lines = new ArrayList<>();
        pause(provider()).ifPresent(lines::add);
        if (separateChatProvider()) {
            pause(chatProvider()).ifPresent(p -> lines.add("Черновики (" + chatProvider() + "): " + p));
        }
        return lines.isEmpty() ? Optional.empty() : Optional.of(String.join("\n", lines));
    }

    private Optional<String> pause(String provider) {
        Pause pause = pauses.get(provider);
        if (pause == null || !pause.until().isAfter(clock.instant())) {
            return Optional.empty();
        }
        return Optional.of("ИИ на паузе до " + LocalTime.ofInstant(pause.until(), clock.getZone())
                .format(DateTimeFormatter.ofPattern("HH:mm")) + ": " + pause.reason());
    }

    /** A typo in AI_CHAT_PROVIDER stops the start instead of failing on the first draft. */
    @PostConstruct
    void checkChatProvider() {
        if (separateChatProvider() && !ChatProviders.isKnown(chatProvider())) {
            throw new IllegalStateException("twinby.ai.chat-provider (AI_CHAT_PROVIDER) is \"" + chatProvider()
                    + "\": expected openai, anthropic, deepseek, gigachat or cursor, or empty for " + provider());
        }
    }

    public String provider() {
        return env.getProperty("spring.ai.model.chat", "openai");
    }

    public String model() {
        return env.getProperty("spring.ai." + provider() + ".chat.options.model", "");
    }

    /** Provider for chat drafts: twinby.ai.chat-provider, or the main provider when that is not set. */
    public String chatProvider() {
        String chat = env.getProperty("twinby.ai.chat-provider", "");
        return chat.isBlank() ? provider() : chat.strip().toLowerCase(Locale.ROOT);
    }

    /** Whether chat drafts go to another provider than everything else. */
    public boolean separateChatProvider() {
        return !chatProvider().equalsIgnoreCase(provider());
    }

    /**
     * Model used for chat drafts: twinby.ai.chat-model, or else the chat provider's own model setting (the main
     * model when drafts stay with the main provider).
     */
    public String chatModel() {
        String chat = env.getProperty("twinby.ai.chat-model", "");
        return chat.isBlank() ? env.getProperty("spring.ai." + chatProvider() + ".chat.options.model", "")
                : chat.strip();
    }

    public boolean isConfigured() {
        return hasKey(provider());
    }

    /** Whether the chat provider has a key; the same as {@link #isConfigured()} when there is no separate one. */
    public boolean isChatConfigured() {
        return hasKey(chatProvider());
    }

    private boolean hasKey(String provider) {
        String key = env.getProperty(keyProperty(provider), "");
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
        return complete(provider(), chatModel, systemPrompt, userText, images, type, null);
    }

    /**
     * A chat draft: on the chat provider (twinby.ai.chat-provider) and with twinby.ai.chat-model when they are set,
     * otherwise like {@link #complete}. All other options come from that provider's settings.
     */
    public <T> T completeChat(String systemPrompt, String userText, Class<T> type) {
        String provider = chatProvider();
        ChatModel model = separateChatProvider() ? chatProviders.chatModel(provider) : chatModel;
        String override = env.getProperty("twinby.ai.chat-model", "");
        return complete(provider, model, systemPrompt, userText, List.of(), type, override);
    }

    /**
     * @param modelName model to use for this request instead of the provider's default (same provider and key);
     *                  null or blank keeps the default
     */
    private <T> T complete(String provider, ChatModel model, String systemPrompt, String userText, List<Image> images,
            Class<T> type, String modelName) {
        BeanOutputConverter<T> converter = new BeanOutputConverter<>(type);
        UserMessage user = UserMessage.builder()
                .text(userText)
                .media(toMedia(images))
                .build();
        // The answer format is the same for every request of a kind, so it goes with the system prompt: the fixed
        // part of the request comes first and providers can reuse it from their prompt cache.
        List<Message> messages = List.of(new SystemMessage(systemPrompt + "\n\n" + converter.getFormat()), user);
        Prompt prompt = modelName == null || modelName.isBlank()
                ? new Prompt(messages)
                : new Prompt(messages, ChatOptions.builder().model(modelName.strip()).build());
        ChatResponse response = call(provider, model, prompt);
        String text = answerText(response);
        if (text == null) {
            throw new AiException(provider + " returned no text", null);
        }
        String json = jsonObject(text);
        if (json == null) {
            String answer = text.strip().replaceAll("\\s+", " ");
            log.warn("{} answered without JSON (a refusal?): {}", provider, answer);
            throw new AiRefusal(provider + " answered without JSON: " + answer, answer);
        }
        try {
            return converter.convert(json);
        } catch (RuntimeException e) {
            throw new AiException(provider + " returned JSON that does not match " + type.getSimpleName(), e);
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

    private ChatResponse call(String provider, ChatModel model, Prompt prompt) {
        Optional<String> paused = pause(provider);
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
            paused = pause(provider);
            if (paused.isPresent()) {
                throw new AiException(paused.get(), null);
            }
            return model.call(prompt);
        } catch (AiException e) {
            throw e;
        } catch (RuntimeException e) {
            pauseOnRefusal(provider, String.valueOf(e.getMessage()));
            throw new AiException(provider + " request failed: " + e.getMessage(), e);
        } finally {
            oneAtATime.release();
        }
    }

    /**
     * HTTP 402 (no credits, in-flight budget) or 429 (rate limit): hold this provider's requests back for Retry-After
     * or a default. Another provider (the chat one) keeps working.
     */
    void pauseOnRefusal(String provider, String message) {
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
        pauses.put(provider, new Pause(clock.instant().plus(pause), reason));
        log.warn("{} requests paused for {} s: {}", provider, pause.toSeconds(), reason);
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
