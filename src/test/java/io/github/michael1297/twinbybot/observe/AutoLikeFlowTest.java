package io.github.michael1297.twinbybot.observe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.michael1297.twinbybot.Screens;
import io.github.michael1297.twinbybot.ai.OpenAiClient;
import io.github.michael1297.twinbybot.device.DeviceAction;
import io.github.michael1297.twinbybot.device.ObserveResponse;
import io.github.michael1297.twinbybot.policy.PolicyEngine;

@SpringBootTest(properties = {
        "twinby.device-token=test-token-0123456789abcdef",
        "TWINBY_HOME=target/test-home",
        "twinby.policy.auto-like=true",
        "twinby.policy.max-auto-likes-per-day=1",
        "twinby.policy.min-action-delay=10ms",
        "twinby.policy.max-action-delay=20ms"})
class AutoLikeFlowTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) throws IOException {
        Path db = Files.createTempFile("twinby-bot-auto", ".db");
        db.toFile().deleteOnExit();
        registry.add("spring.datasource.url", () -> "jdbc:sqlite:" + db);
    }

    @Autowired
    ObserveService observeService;
    @Autowired
    PolicyEngine policy;
    @Autowired
    ObjectMapper mapper;

    @MockitoBean
    OpenAiClient openAi;

    @Test
    void swipesOncePerCardAndStopsAtDailyCap() throws Exception {
        when(openAi.completeJson(anyString(), any(), eq("profile_score"), any())).thenReturn(mapper.readTree("""
                {"verdict":"LIKE","score":90,"reasons":["ok"],"redFlags":[]}"""));

        ObserveResponse phoneCannotSwipe = observeService.observe(Screens.feedCard("Анна", 27, "Горы").request());
        ObserveResponse first = observeService.observe(Screens.feedCard("Анна", 27, "Горы").autoSwipe().request());
        ObserveResponse sameCardAgain = observeService.observe(
                Screens.feedCard("Анна", 27, "Горы").autoSwipe().request());
        ObserveResponse nextCard = observeService.observe(Screens.feedCard("Оля", 29, "Книги").autoSwipe().request());

        // Server auto-like alone is not enough: a phone without auto-swipe gets a hint.
        assertThat(phoneCannotSwipe.actions()).singleElement()
                .satisfies(action -> assertThat(action.type()).isEqualTo(DeviceAction.Type.NOTIFY));

        assertThat(first.status()).isEqualTo("auto-like");
        assertThat(first.actions()).singleElement().satisfies(action -> {
            assertThat(action.type()).isEqualTo(DeviceAction.Type.SWIPE_RIGHT);
            assertThat(action.delayMs()).isBetween(10L, 20L);
        });
        assertThat(sameCardAgain.actions()).isEmpty();
        assertThat(policy.autoLikesToday()).isEqualTo(1);
        // Cap reached: back to hints instead of swipes.
        assertThat(nextCard.actions()).singleElement()
                .satisfies(action -> assertThat(action.type()).isEqualTo(DeviceAction.Type.NOTIFY));
    }
}
