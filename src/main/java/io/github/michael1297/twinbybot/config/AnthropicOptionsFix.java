package io.github.michael1297.twinbybot.config;

import org.springframework.ai.model.anthropic.autoconfigure.AnthropicChatProperties;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring AI 1.1 defaults Anthropic's temperature to 0.8 and an empty property cannot unset it, but current
 * Claude models answer 400 to any sampling parameter. Clear them once the properties are bound, before the
 * chat model is built from them. Set them explicitly only for older models that still accept them.
 */
@Configuration(proxyBeanMethods = false)
public class AnthropicOptionsFix {

    @Bean
    static BeanPostProcessor anthropicSamplingParametersRemover() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof AnthropicChatProperties properties) {
                    properties.getOptions().setTemperature(null);
                    properties.getOptions().setTopP(null);
                    properties.getOptions().setTopK(null);
                }
                return bean;
            }
        };
    }
}
