package io.github.michael1297.twinbybot.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.mock.env.MockEnvironment;

class AiClientTest {

    private final ChatModel chatModel = mock(ChatModel.class);
    private final MockEnvironment env = new MockEnvironment()
            .withProperty("spring.ai.model.chat", "deepseek")
            .withProperty("spring.ai.deepseek.api-key", "sk-test")
            .withProperty("spring.ai.deepseek.chat.options.model", "deepseek-chat");
    private final AiClient client = new AiClient(chatModel, env, java.time.Clock.systemUTC());

    @Test
    void mapsJsonAnswerOntoRecordEvenInMarkdownFence() {
        reply(text("```json\n{\"verdict\":\"LIKE\",\"score\":81,\"reasons\":[\"горы\"],\"redFlags\":[]}\n```"));

        ProfileScorer.Answer answer = client.complete("system", "user", List.of(), ProfileScorer.Answer.class);

        assertThat(answer).isEqualTo(new ProfileScorer.Answer("LIKE", 81, List.of("горы"), List.of(), null));
    }

    @Test
    void skipsThinkingGenerations() {
        // Claude with adaptive thinking: an empty thinking block first, then the answer
        AssistantMessage thinking = AssistantMessage.builder().content("")
                .properties(Map.of("thinking", true, "signature", "sig")).build();
        reply(new Generation(thinking),
                text("{\"message\":\"Привет!\",\"handoff\":false,\"handoffReason\":\"\"}"));

        ConversationAgent.Answer answer = client.complete("s", "u", List.of(), ConversationAgent.Answer.class);

        assertThat(answer.message()).isEqualTo("Привет!");
    }

    @Test
    void wrapsProviderErrors() {
        when(chatModel.call(any(Prompt.class))).thenThrow(new RuntimeException("429 insufficient_quota"));

        assertThatThrownBy(() -> client.complete("s", "u", List.of(), ConversationAgent.Answer.class))
                .isInstanceOf(AiClient.AiException.class)
                .hasMessageContaining("deepseek")
                .hasMessageContaining("429");
    }

    @Test
    void reportsProviderModelAndKeyState() {
        assertThat(client.provider()).isEqualTo("deepseek");
        assertThat(client.model()).isEqualTo("deepseek-chat");
        assertThat(client.isConfigured()).isTrue();

        env.setProperty("spring.ai.deepseek.api-key", AiClient.KEY_NOT_SET);
        assertThat(client.isConfigured()).isFalse();
    }

    private void reply(Generation... generations) {
        when(chatModel.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of(generations)));
    }

    private static Generation text(String content) {
        return new Generation(new AssistantMessage(content));
    }
}
