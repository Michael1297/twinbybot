package io.github.michael1297.twinbybot.ai.cursor;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Cursor as the chat model when {@code spring.ai.model.chat} (AI_PROVIDER) is {@code cursor}. Spring AI has no Cursor
 * starter, so the model is declared here; the bridge process starts with the first request, not with the server.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "cursor")
@EnableConfigurationProperties(CursorProperties.class)
public class CursorConfig {

    @Bean
    CursorBridge cursorBridge(CursorProperties props, ObjectMapper json) {
        return new CursorBridge(props, json);
    }

    @Bean
    ChatModel cursorChatModel(CursorBridge bridge, CursorProperties props, ObjectMapper json) {
        return new CursorChatModel(bridge, props, json);
    }
}
