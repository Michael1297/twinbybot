package io.github.michael1297.twinbybot.profile;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import io.github.michael1297.twinbybot.Screens;

class ProfileExtractorTest {

    private final ProfileExtractor extractor = new ProfileExtractor();

    @Test
    void readsNameAgeBioAndCompatibility() {
        ProfileCard card = extractor.extract(Screens.feedCard("Анна", 27, "Люблю горы и кофе").screen()).orElseThrow();

        assertThat(card.name()).isEqualTo("Анна");
        assertThat(card.age()).isEqualTo(27);
        assertThat(card.compatibility()).isEqualTo(87);
        assertThat(card.bio()).isEqualTo("Люблю горы и кофе");
    }

    @Test
    void nameAndAgeOnSeparateLines() {
        ProfileCard card = extractor.extract(Screens.twinby()
                .text("Мария", 1500).text("31 год", 1560).text("Фотограф, 3 км от вас", 1620).screen()).orElseThrow();

        assertThat(card.name()).isEqualTo("Мария");
        assertThat(card.age()).isEqualTo(31);
        assertThat(card.bio()).isEqualTo("Фотограф, 3 км от вас");
    }

    @Test
    void sameCardGivesSameFingerprint() {
        String first = extractor.extract(Screens.feedCard("Анна", 27, "Люблю  горы").screen()).orElseThrow()
                .fingerprint();
        String second = extractor.extract(Screens.feedCard("Анна", 27, "люблю горы").screen()).orElseThrow()
                .fingerprint();
        String other = extractor.extract(Screens.feedCard("Анна", 28, "люблю горы").screen()).orElseThrow()
                .fingerprint();

        assertThat(first).isEqualTo(second).isNotEqualTo(other);
    }

    @Test
    void noCardWithoutNameAndAge() {
        assertThat(extractor.extract(Screens.twinby().text("Лента", 100).text("Чаты", 2300).screen())).isEmpty();
    }
}
