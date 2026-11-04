package io.github.michael1297.twinbybot.ai;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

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
import org.springframework.util.MimeTypeUtils;

/**
 * Provider-neutral access to the chat model through Spring AI. Which provider answers (OpenAI, Anthropic,
 * DeepSeek, or anything OpenAI-compatible) is decided by {@code spring.ai.model.chat}; this class only sends
 * a system prompt and a user message and maps the JSON answer onto a record.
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

    private final ChatModel chatModel;
    private final Environment env;

    public AiClient(ChatModel chatModel, Environment env) {
        this.chatModel = chatModel;
        this.env = env;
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
        String key = env.getProperty("spring.ai." + provider() + ".api-key", "");
        return !key.isBlank() && !KEY_NOT_SET.equals(key);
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
        ChatResponse response;
        try {
            response = chatModel.call(prompt);
        } catch (RuntimeException e) {
            throw new AiException(provider() + " request failed: " + e.getMessage(), e);
        }
        String text = answerText(response);
        if (text == null) {
            throw new AiException(provider() + " returned no text", null);
        }
        try {
            return converter.convert(text);
        } catch (RuntimeException e) {
            throw new AiException(provider() + " returned JSON that does not match " + type.getSimpleName(), e);
        }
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
