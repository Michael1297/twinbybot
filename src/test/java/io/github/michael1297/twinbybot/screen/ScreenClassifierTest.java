package io.github.michael1297.twinbybot.screen;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import io.github.michael1297.twinbybot.Screens;
import io.github.michael1297.twinbybot.profile.ProfileExtractor;

class ScreenClassifierTest {

    private final ScreenClassifier classifier = new ScreenClassifier(new ProfileExtractor());

    @Test
    void feedCardIsFeed() {
        assertThat(classify(Screens.feedCard("Анна", 27, "Люблю горы и кофе"))).isEqualTo(ScreenType.FEED);
    }

    @Test
    void limitSheetOverFeedWins() {
        Screens screen = Screens.feedCard("Анна", 27, "Люблю горы")
                .text("Слишком много лайков, будьте избирательнее!", 900);
        assertThat(classify(screen)).isEqualTo(ScreenType.ANOMALY_LIMIT);
    }

    @Test
    void stopScreens() {
        assertThat(classify(Screens.twinby().text("Лайки закончились", 500))).isEqualTo(ScreenType.LIKES_LIMIT);
        assertThat(classify(Screens.twinby().text("Аккаунт заблокирован", 500))).isEqualTo(ScreenType.BLOCKED);
        assertThat(classify(Screens.twinby().text("Пройдите верификацию", 500))).isEqualTo(ScreenType.VERIFICATION);
        assertThat(classify(Screens.twinby().text("Вы отправляете сообщения слишком часто. Подождите немного", 500)))
                .isEqualTo(ScreenType.MESSAGE_RATE_LIMIT);
    }

    @Test
    void matchAndChat() {
        assertThat(classify(Screens.twinby().text("Новая пара!", 500).text("Перейти в чат", 900)))
                .isEqualTo(ScreenType.MATCH);
        assertThat(classify(Screens.twinby().text("Анна", 150).incoming("Привет", 600).input("Сообщение...")))
                .isEqualTo(ScreenType.CHAT);
    }

    @Test
    void paywallNeedsTwoMarkers() {
        assertThat(classify(Screens.twinby().text("Twinby Премиум", 300).text("Безлимит", 600)))
                .isEqualTo(ScreenType.PAYWALL);
        assertThat(classify(Screens.twinby().text("Twinby Премиум", 300))).isEqualTo(ScreenType.UNKNOWN);
    }

    @Test
    void otherAppIsIgnored() {
        assertThat(classify(Screens.feedCard("Анна", 27, "x").pkg("org.telegram.messenger")))
                .isEqualTo(ScreenType.OTHER_APP);
    }

    private ScreenType classify(Screens screens) {
        return classifier.classify(screens.screen());
    }
}
