package io.github.michael1297.twinbybot.screen;

import org.springframework.stereotype.Component;

import io.github.michael1297.twinbybot.profile.ProfileExtractor;

/**
 * Rule-based screen recognition. Order matters: blocking and limit screens win over everything,
 * because they are often shown as a sheet on top of the feed.
 * Russian markers are taken from the strings in Twinby 2.5.0; English ones are partly guessed.
 * Both need checking against real screen dumps.
 */
@Component
public class ScreenClassifier {

    private final ProfileExtractor profileExtractor;

    public ScreenClassifier(ProfileExtractor profileExtractor) {
        this.profileExtractor = profileExtractor;
    }

    public ScreenType classify(Screen screen) {
        if (!screen.isTwinby()) {
            return ScreenType.OTHER_APP;
        }
        if (screen.containsAny("Аккаунт заблокирован", "Account is blocked", "Придется создать новый аккаунт")) {
            return ScreenType.BLOCKED;
        }
        if (screen.containsAny("Как только ограничения будут сняты", "Restricted content")) {
            return ScreenType.RESTRICTED;
        }
        if (screen.containsAny("Слишком много лайков", "Too many likes")) {
            return ScreenType.ANOMALY_LIMIT;
        }
        if (screen.containsAny("Вы отправляете сообщения слишком часто", "sending messages too often")) {
            return ScreenType.MESSAGE_RATE_LIMIT;
        }
        if (screen.containsAny("Лайки закончились", "out of likes")) {
            return ScreenType.LIKES_LIMIT;
        }
        if (screen.containsAny("Пройдите верификацию", "Поместите лицо в овал", "Pass verification")) {
            return ScreenType.VERIFICATION;
        }
        if (screen.containsAny("captcha", "капча", "не робот", "not a robot")) {
            return ScreenType.CAPTCHA;
        }
        if (screen.containsAny("Ведутся технические работы", "technical work")) {
            return ScreenType.TECH_WORK;
        }
        if (screen.containsAny("Проверьте интернет-соединение", "Check your internet connection")) {
            return ScreenType.NO_CONNECTION;
        }
        if (screen.containsAny("Новая пара", "Создана новая пара", "It's a match", "New match")) {
            return ScreenType.MATCH;
        }
        if (screen.containsAny("Потенциальные пары закончились")) {
            return ScreenType.FEED_EMPTY;
        }
        if (screen.hasEditableField() && screen.containsAny("Сообщение", "Message", "Напишите интересное сообщение")) {
            return ScreenType.CHAT;
        }
        if (screen.countOf("Премиум", "подписк", "Безлимит", "Доступны в подписке", "Premium", "subscription") >= 2) {
            return ScreenType.PAYWALL;
        }
        if (profileExtractor.extract(screen).isPresent()) {
            return ScreenType.FEED;
        }
        if (screen.containsAny("Чаты", "Непрочитанные сообщения")) {
            return ScreenType.CHATS_LIST;
        }
        return ScreenType.UNKNOWN;
    }
}
