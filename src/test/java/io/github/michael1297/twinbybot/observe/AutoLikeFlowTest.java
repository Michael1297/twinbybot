package io.github.michael1297.twinbybot.observe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import io.github.michael1297.twinbybot.Screens;
import io.github.michael1297.twinbybot.ai.AiClient;
import io.github.michael1297.twinbybot.ai.ProfileScorer;
import io.github.michael1297.twinbybot.device.DeviceAction;
import io.github.michael1297.twinbybot.device.ObserveResponse;
import io.github.michael1297.twinbybot.device.SwipeLimits;
import io.github.michael1297.twinbybot.policy.PolicyEngine;

@SpringBootTest(properties = {
        "twinby.device-token=test-token-0123456789abcdef",
        "TWINBY_HOME=target/test-home"})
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

    @MockitoBean
    AiClient ai;

    /** Set in the phone's app: one like a day, short pauses. */
    static final SwipeLimits LIMITS = new SwipeLimits(1, 10, 20);

    @Test
    void swipesOncePerCardAndStopsAtDailyCap() throws Exception {
        when(ai.complete(anyString(), anyString(), any(), eq(ProfileScorer.Answer.class))).thenReturn(
                new ProfileScorer.Answer("LIKE", 90, List.of("ok"), List.of(), null));

        ObserveResponse phoneCannotSwipe = observeService.observe(Screens.feedCard("Анна", 27, "Горы").request());
        ObserveResponse first = observeService.observe(
                Screens.feedCard("Анна", 27, "Горы").autoSwipe().limits(LIMITS).request());
        ObserveResponse sameCardAgain = observeService.observe(
                Screens.feedCard("Анна", 27, "Горы").autoSwipe().limits(LIMITS).request());
        ObserveResponse nextCard = observeService.observe(
                Screens.feedCard("Оля", 29, "Книги").autoSwipe().limits(LIMITS).request());

        // The phone's switch decides: without autoSwipe the server answers with a hint.
        assertThat(phoneCannotSwipe.actions()).singleElement()
                .satisfies(action -> assertThat(action.type()).isEqualTo(DeviceAction.Type.NOTIFY));
        assertThat(phoneCannotSwipe.status()).isEqualTo("copilot");

        assertThat(first.status()).isEqualTo("auto-like");
        assertThat(first.actions()).singleElement().satisfies(action -> {
            assertThat(action.type()).isEqualTo(DeviceAction.Type.SWIPE_RIGHT);
            assertThat(action.delayMs()).isBetween(10L, 20L);
        });
        assertThat(sameCardAgain.actions()).isEmpty();
        assertThat(policy.autoLikesToday()).isEqualTo(1);
        // Cap reached: back to hints instead of swipes, and the status says so.
        assertThat(nextCard.actions()).singleElement()
                .satisfies(action -> assertThat(action.type()).isEqualTo(DeviceAction.Type.NOTIFY));
        assertThat(nextCard.status()).contains("дневной лимит 1 исчерпан");
    }
}
