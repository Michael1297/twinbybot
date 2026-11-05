package io.github.michael1297.twinbybot.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.SystemEnvironmentPropertySourceEnvironmentPostProcessor;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

class LineEndingCleanerTest {

    private final LineEndingCleaner cleaner = new LineEndingCleaner(Supplier::get);

    private final Properties systemProperties = new Properties();

    private StandardEnvironment environment(Map<String, Object> variables) {
        StandardEnvironment env = new StandardEnvironment();
        MutablePropertySources sources = env.getPropertySources();
        sources.replace(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                new SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, variables));
        sources.replace(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME,
                new PropertiesPropertySource(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME, systemProperties));
        return env;
    }

    @Test
    void stripsTrailingCrLfFromEnvironmentVariables() {
        StandardEnvironment env = environment(new HashMap<>(Map.of(
                "AI_PROVIDER", "openai\r", "OPENAI_API_KEY", "sk-test\r\n", "OPENAI_MODEL", "gpt-4o-mini")));

        cleaner.postProcessEnvironment(env, null);

        assertThat(env.getProperty("AI_PROVIDER")).isEqualTo("openai");
        assertThat(env.getProperty("OPENAI_API_KEY")).isEqualTo("sk-test");
        assertThat(env.getProperty("OPENAI_MODEL")).isEqualTo("gpt-4o-mini");
    }

    @Test
    void cleanedValuesSurviveBootWrapperAndRelaxedBinding() {
        StandardEnvironment env = environment(new HashMap<>(Map.of("SPRING_AI_MODEL_CHAT", "deepseek\r")));

        cleaner.postProcessEnvironment(env, null);
        // Boot then wraps the variables in its own source; the cleaned values must survive that
        new SystemEnvironmentPropertySourceEnvironmentPostProcessor().postProcessEnvironment(env, new SpringApplication());

        assertThat(Binder.get(env).bind("spring.ai.model.chat", String.class).get()).isEqualTo("deepseek");
    }

    @Test
    void stripsSystemPropertiesIncludingOnesSetLater() {
        systemProperties.setProperty("twinby.device-token", "token\r");
        StandardEnvironment env = environment(new HashMap<>());

        cleaner.postProcessEnvironment(env, null);
        systemProperties.setProperty("later", "value\r");

        assertThat(env.getProperty("twinby.device-token")).isEqualTo("token");
        assertThat(env.getProperty("later")).isEqualTo("value");
    }

    @Test
    void leavesCleanSourcesAndLineSeparatorUntouched() {
        systemProperties.setProperty("line.separator", "\r\n");
        StandardEnvironment env = environment(new HashMap<>(Map.of("AI_PROVIDER", "openai")));
        Object envSource = env.getPropertySources().get(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        Object propsSource = env.getPropertySources().get(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);

        cleaner.postProcessEnvironment(env, null);

        assertThat(env.getPropertySources().get(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME)).isSameAs(envSource);
        assertThat(env.getPropertySources().get(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME)).isSameAs(propsSource);
    }
}
