package io.github.michael1297.twinbybot.chat;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import io.github.michael1297.twinbybot.Screens;
import io.github.michael1297.twinbybot.chat.ChatMessage.Direction;
import io.github.michael1297.twinbybot.chat.ChatScreenParser.ChatLine;

class ChatScreenParserTest {

    private final ChatScreenParser parser = new ChatScreenParser();

    @Test
    void readsPeerAndBubblesInOrder() {
        ChatScreenParser.ChatScreen chat = parser.parse(Screens.twinby()
                .text("Анна", 150)
                .text("Сегодня", 500)
                .outgoing("Привет! Где эти горы на фото?\n12:01", 600)
                .incoming("Привет) Это Алтай", 800)
                .input("Сообщение...")
                .screen()).orElseThrow();

        assertThat(chat.peerName()).isEqualTo("Анна");
        assertThat(chat.empty()).isFalse();
        assertThat(chat.lines()).containsExactly(
                new ChatLine(Direction.OUT, "Привет! Где эти горы на фото?"),
                new ChatLine(Direction.IN, "Привет) Это Алтай"));
    }

    @Test
    void emptyChatHasNoLines() {
        ChatScreenParser.ChatScreen chat = parser.parse(Screens.twinby()
                .text("Анна", 150)
                .text("Напишите интересное сообщение,", 1000)
                .text("Может, начать с комплимента?", 1080)
                .input("Сообщение...")
                .screen()).orElseThrow();

        assertThat(chat.empty()).isTrue();
        assertThat(chat.lines()).isEmpty();
    }
}
