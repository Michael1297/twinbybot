package io.github.michael1297.twinbybot.ai;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.model.anthropic.autoconfigure.AnthropicChatAutoConfiguration;
import org.springframework.ai.model.deepseek.autoconfigure.DeepSeekChatAutoConfiguration;
import org.springframework.ai.model.openai.autoconfigure.OpenAiChatAutoConfiguration;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedCaseInsensitiveMap;

import chat.giga.springai.autoconfigure.GigaChatAutoConfiguration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import io.github.michael1297.twinbybot.ai.cursor.CursorConfig;
import io.github.michael1297.twinbybot.config.AnthropicOptionsFix;

/**
 * The chat model of a provider other than the main one ({@code spring.ai.model.chat}), for chat drafts on
 * {@code twinby.ai.chat-provider}. Spring AI builds the model of one provider only, chosen by that property, so the
 * second one gets a small child context of its own: just that provider's auto-configuration, with the property set to
 * it. Keys, models and options come from the same {@code spring.ai.<provider>.*} settings; retries, the HTTP client
 * and its timeouts are the main context's beans. Built on first use, closed with the server.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChatProviders implements DisposableBean {

    /**
     * What builds each provider's chat model; the same classes the main context uses for AI_PROVIDER. Looked up with
     * AI_CHAT_PROVIDER as typed, so the case does not matter.
     */
    private static final Map<String, List<Class<?>>> CONFIGURATION = new LinkedCaseInsensitiveMap<>() {{
        put("openai", List.of(OpenAiChatAutoConfiguration.class));
        put("anthropic", List.of(AnthropicChatAutoConfiguration.class, AnthropicOptionsFix.class));
        put("deepseek", List.of(DeepSeekChatAutoConfiguration.class));
        put("gigachat", List.of(GigaChatAutoConfiguration.class));
        put("cursor", List.of(CursorConfig.class));
    }};

    private final ConfigurableApplicationContext parent;

    private AnnotationConfigApplicationContext child;
    private ChatModel model;

    /** Whether {@link #chatModel} can build a model for this provider. */
    public static boolean isKnown(String provider) {
        return CONFIGURATION.containsKey(provider);
    }

    /** The provider's chat model; the first call builds it. Only one extra provider is ever asked for. */
    public synchronized ChatModel chatModel(String provider) {
        if (model == null) {
            List<Class<?>> classes = CONFIGURATION.get(provider);
            // Spring AI's conditions compare spring.ai.model.chat with the lower-case names.
            String name = provider.toLowerCase(Locale.ROOT);
            if (classes == null) {
                throw new IllegalArgumentException("Unknown AI provider for chats: " + provider
                        + " (expected one of " + CONFIGURATION.keySet() + ")");
            }
            AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
            // The parent's settings and beans, with this provider as the one Spring AI builds.
            context.setParent(parent);
            context.getEnvironment().getPropertySources().addFirst(
                    new MapPropertySource("chatProvider", Map.of("spring.ai.model.chat", name)));
            context.register(classes.toArray(Class<?>[]::new));
            context.refresh();
            child = context;
            model = context.getBean(ChatModel.class);
            log.info("Chat drafts use {} ({})", name, model.getClass().getSimpleName());
        }
        return model;
    }

    @Override
    public synchronized void destroy() {
        if (child != null) {
            child.close();
        }
    }
}
