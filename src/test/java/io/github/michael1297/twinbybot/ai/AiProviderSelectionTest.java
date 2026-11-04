package io.github.michael1297.twinbybot.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import io.github.michael1297.twinbybot.TwinbyBotApplication;

/** AI_PROVIDER picks exactly one Spring AI chat model, and the app starts without any API key set. */
class AiProviderSelectionTest {

    @ParameterizedTest
    @CsvSource({
            "openai,    org.springframework.ai.openai.OpenAiChatModel,       gpt-4o-mini",
            "anthropic, org.springframework.ai.anthropic.AnthropicChatModel, claude-opus-5-5",
            "deepseek,  org.springframework.ai.deepseek.DeepSeekChatModel,   deepseek-chat"})
    void providerSelectsItsChatModel(String provider, String modelClass, String model) throws IOException {
        try (ConfigurableApplicationContext ctx = start(provider)) {
            assertThat(ctx.getBeansOfType(ChatModel.class)).hasSize(1);
            assertThat(ctx.getBean(ChatModel.class).getClass().getName()).isEqualTo(modelClass);

            AiClient ai = ctx.getBean(AiClient.class);
            assertThat(ai.provider()).isEqualTo(provider);
            assertThat(ai.model()).isEqualTo(model);
            assertThat(ai.isConfigured()).isFalse();
        }
    }

    @ParameterizedTest
    @CsvSource("anthropic")
    void anthropicSendsNoTemperature(String provider) throws IOException {
        // Current Claude models answer 400 to temperature/top_p/top_k.
        try (ConfigurableApplicationContext ctx = start(provider)) {
            AnthropicChatOptions options = (AnthropicChatOptions) ctx.getBean(AnthropicChatModel.class)
                    .getDefaultOptions();
            assertThat(options.getTemperature()).isNull();
            assertThat(options.getTopP()).isNull();
            assertThat(options.getTopK()).isNull();
            assertThat(options.getMaxTokens()).isEqualTo(4096);
        }
    }

    private static ConfigurableApplicationContext start(String provider) throws IOException {
        Path db = Files.createTempFile("twinby-bot-ai", ".db");
        db.toFile().deleteOnExit();
        // Command-line arguments: they outrank application.yml (builder .properties() would not)
        return new SpringApplicationBuilder(TwinbyBotApplication.class)
                .web(WebApplicationType.NONE)
                .run("--AI_PROVIDER=" + provider,
                        "--TWINBY_HOME=target/test-home",
                        "--twinby.device-token=test-token-0123456789abcdef",
                        "--spring.datasource.url=jdbc:sqlite:" + db);
    }
}
