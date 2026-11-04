package io.github.michael1297.twinbybot.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class DeviceTokenInterceptorTest {

    @Test
    void refusesMissingOrShortToken() {
        assertThatThrownBy(() -> new DeviceTokenInterceptor(withToken("")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 24");
        assertThatThrownBy(() -> new DeviceTokenInterceptor(withToken("change-me")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void acceptsLongToken() {
        assertThatCode(() -> new DeviceTokenInterceptor(withToken("0123456789abcdef0123456789abcdef")))
                .doesNotThrowAnyException();
    }

    private static BotProperties withToken(String token) {
        return new BotProperties(token, null, null, null, null);
    }
}
