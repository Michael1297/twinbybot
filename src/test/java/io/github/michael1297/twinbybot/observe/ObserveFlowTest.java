package io.github.michael1297.twinbybot.observe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.michael1297.twinbybot.Screens;
import io.github.michael1297.twinbybot.ai.AiClient;
import io.github.michael1297.twinbybot.ai.ConversationAgent;
import io.github.michael1297.twinbybot.ai.ProfileScorer;
import io.github.michael1297.twinbybot.device.DeviceAction;
import io.github.michael1297.twinbybot.device.ObserveRequest;
import io.github.michael1297.twinbybot.device.ObserveResponse;
import io.github.michael1297.twinbybot.screen.ScreenType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "twinby.device-token=" + ObserveFlowTest.TOKEN,
        "TWINBY_HOME=target/test-home"})
@AutoConfigureMockMvc
class ObserveFlowTest {

    static final String TOKEN = "test-token-0123456789abcdef";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) throws IOException {
        Path db = Files.createTempFile("twinby-bot-test", ".db");
        db.toFile().deleteOnExit();
        registry.add("spring.datasource.url", () -> "jdbc:sqlite:" + db);
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper mapper;
    @Autowired
    JdbcClient jdbc;

    @MockitoBean
    AiClient ai;

    @BeforeEach
    void reset() throws Exception {
        for (String table : List.of("draft", "chat_message", "conversation", "decision", "profile", "app_state")) {
            jdbc.sql("delete from " + table).update();
        }
        when(ai.isConfigured()).thenReturn(true);
        when(ai.complete(anyString(), anyString(), any(), eq(ProfileScorer.Answer.class))).thenReturn(
                new ProfileScorer.Answer("LIKE", 88, List.of("Горы и походы — как у вас"), List.of(), null));
        when(ai.complete(anyString(), anyString(), any(), eq(ConversationAgent.Answer.class), any())).thenReturn(
                new ConversationAgent.Answer("Алтай! Какой маршрут?", false, ""));
    }

    @Test
    void rejectsCallsWithoutToken() throws Exception {
        mvc.perform(post("/api/v1/observe").contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Screens.feedCard("Анна", 27, "Горы").request())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void feedCardIsScoredOnceAndHinted() throws Exception {
        ObserveRequest card = Screens.feedCard("Анна", 27, "Люблю горы и походы").request();

        ObserveResponse first = observe(card);
        ObserveResponse second = observe(card);

        assertThat(first.screen()).isEqualTo(ScreenType.FEED);
        assertThat(first.status()).isEqualTo("copilot");
        assertThat(first.actions()).singleElement().satisfies(action -> {
            assertThat(action.type()).isEqualTo(DeviceAction.Type.NOTIFY);
            assertThat(action.title()).isEqualTo("👍 Лайк · 88% · Анна");
            assertThat(action.text()).contains("Горы и походы");
        });
        assertThat(second.actions()).isEqualTo(first.actions());
        verify(ai, times(1)).complete(anyString(), anyString(), any(), eq(ProfileScorer.Answer.class));
    }

    @Test
    void ageOutsideRangeIsSkippedWithoutModel() throws Exception {
        ObserveResponse response = observe(Screens.feedCard("Ира", 17, "Привет").request());

        assertThat(response.actions()).singleElement()
                .satisfies(action -> assertThat(action.title()).startsWith("👎 Пропуск · 0%"));
        verify(ai, never()).complete(anyString(), anyString(), any(), eq(ProfileScorer.Answer.class));
    }

    @Test
    void anomalyLimitPausesUntilTimeoutAndResumeClearsIt() throws Exception {
        ObserveResponse stop = observe(Screens.twinby().text("Слишком много лайков, будьте избирательнее!", 900)
                .request());
        ObserveResponse whilePaused = observe(Screens.feedCard("Анна", 27, "Горы").request());

        assertThat(stop.actions()).singleElement()
                .satisfies(action -> assertThat(action.type()).isEqualTo(DeviceAction.Type.STOP));
        assertThat(whilePaused.status()).startsWith("paused: ANOMALY_LIMIT until ");
        assertThat(whilePaused.actions()).isEmpty();
        verify(ai, never()).complete(anyString(), anyString(), any(), eq(ProfileScorer.Answer.class));

        mvc.perform(post("/api/v1/resume").header("X-Device-Token", TOKEN)).andExpect(status().isOk());
        assertThat(observe(Screens.feedCard("Анна", 27, "Горы").request()).actions()).hasSize(1);
    }

    @Test
    void incomingMessageGetsOneDraftWithCopy() throws Exception {
        observe(Screens.feedCard("Анна", 27, "Люблю горы и походы").request());
        ObserveRequest chat = Screens.twinby()
                .text("Анна", 150)
                .outgoing("Привет! Где эти горы на фото?", 600)
                .incoming("Привет) Это Алтай", 800)
                .input("Сообщение...")
                .request();

        ObserveResponse first = observe(chat);
        ObserveResponse second = observe(chat);

        assertThat(first.screen()).isEqualTo(ScreenType.CHAT);
        assertThat(first.actions()).extracting(DeviceAction::type)
                .containsExactly(DeviceAction.Type.NOTIFY, DeviceAction.Type.COPY_TEXT);
        assertThat(first.actions().get(1).text()).isEqualTo("Алтай! Какой маршрут?");
        assertThat(second.actions()).isEqualTo(first.actions());
        verify(ai, times(1)).complete(anyString(), anyString(), any(), eq(ConversationAgent.Answer.class), any());
        assertThat(jdbc.sql("select count(*) from chat_message").query(Long.class).single()).isEqualTo(2);
        assertThat(jdbc.sql("select profile_id from conversation").query(Long.class).single()).isNotNull();
    }

    @Test
    void phoneRequestHandsOffWithoutCopy() throws Exception {
        ObserveResponse response = observe(Screens.twinby()
                .text("Анна", 150)
                .incoming("Давай созвонимся, скинь номер", 800)
                .input("Сообщение...")
                .request());

        assertThat(response.actions()).singleElement().satisfies(action -> {
            assertThat(action.type()).isEqualTo(DeviceAction.Type.NOTIFY);
            assertThat(action.title()).startsWith("✋ Ответьте сами");
        });
    }

    @Test
    void matchAfterLikeDraftsOpenerForLikedProfile() throws Exception {
        observe(Screens.feedCard("Анна", 27, "Люблю горы и походы").request());

        ObserveResponse match = observe(Screens.twinby().text("Новая пара!", 500).text("Перейти в чат", 900)
                .request());

        assertThat(match.screen()).isEqualTo(ScreenType.MATCH);
        assertThat(match.actions()).extracting(DeviceAction::title).first().isEqualTo("Новая пара: Анна");
        assertThat(jdbc.sql("select matched_at from conversation where peer_name = 'Анна'").query(String.class)
                .single()).isNotNull();
    }

    @Test
    void statusEndpointReportsLimitsAndAi() throws Exception {
        String body = mvc.perform(get("/api/v1/status").header("X-Device-Token", TOKEN))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(mapper.readTree(body).path("maxAutoLikesPerDay").asInt()).isEqualTo(30);
    }

    private ObserveResponse observe(ObserveRequest request) throws Exception {
        String body = mvc.perform(post("/api/v1/observe")
                        .header("X-Device-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return mapper.readValue(body, ObserveResponse.class);
    }

}
