package io.github.michael1297.twinbybot.screen;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import io.github.michael1297.twinbybot.device.UiNode;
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

    /** Full-screen ads open in the ad SDK's own activity (Google Mobile Ads, Yandex Mobile Ads). */
    public static boolean isAdActivity(String activity) {
        if (activity == null) {
            return false;
        }
        String a = activity.toLowerCase(Locale.ROOT);
        return a.contains("adactivity") || a.contains(".ads.") || a.contains("interstitial") || a.contains("rewarded");
    }

    /**
     * Ad cards carry a sponsored label on its own line ("Реклама", "Реклама. 18+", "Ad"); "реклам" with any ending
     * also covers a cut-off or inflected label.
     */
    private static final Pattern AD_LABEL = Pattern.compile(
            "^(реклам\\p{L}*|ad|ads|advertisement|sponsored|спонсорский контент)(\\s*[.·|].*)?$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /**
     * Russian law marks every ad with an erid token and the advertiser's details (ИНН / ОГРН). They may stand on their
     * own lines or all in one: "Реклама. ООО “Твинби”. ИНН: 9703149191. 18+ Erid:2W5zFJw7CLz".
     */
    private static final Pattern ERID = Pattern.compile(
            "(?<![\\p{L}\\d])erid\\s*[:：]?\\s*[A-Za-z0-9]{6,}", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern ADVERTISER_ID = Pattern.compile(
            "(?<![\\p{L}\\d])(инн|огрн|огрнип)\\s*[:№]?\\s*\\d{10,15}", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Twinby's button with the ad's details, on feed ads that print no erid/ИНН themselves. */
    private static final Pattern AD_INFO = Pattern.compile("^(о рекламе|об объявлении|about (this )?ad)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /**
     * Marking no profile carries: an erid token, or the sponsored label together with the advertiser's ИНН/ОГРН or
     * Twinby's "О рекламе" button. Twinby marks its own Premium promos the same way, and those count as ads too.
     */
    public static boolean hasLegalAdMarking(Screen screen) {
        List<String> lines = screen.lines();
        if (lines.stream().anyMatch(line -> ERID.matcher(line).find())) {
            return true;
        }
        return hasAdLabel(screen) && lines.stream().anyMatch(line -> ADVERTISER_ID.matcher(line).find()
                || AD_INFO.matcher(line).matches());
    }

    /**
     * A line with an erid token, the advertiser's ИНН/ОГРН or Twinby's "О рекламе" button: the details printed at
     * the bottom of an ad.
     */
    public static boolean isAdMarking(String line) {
        return ERID.matcher(line).find() || ADVERTISER_ID.matcher(line).find() || AD_INFO.matcher(line).matches();
    }

    public static boolean isAdLabel(String line) {
        return AD_LABEL.matcher(line).matches();
    }

    static boolean hasAdLabel(Screen screen) {
        return screen.lines().stream().anyMatch(ScreenClassifier::isAdLabel);
    }

    /** Index of the first node with the sponsored label or ad marking, or -1. */
    public static int firstAdNode(Screen screen) {
        List<UiNode> nodes = screen.nodes();
        for (int i = 0; i < nodes.size(); i++) {
            for (String line : Screen.linesOf(nodes.get(i))) {
                if (isAdLabel(line) || isAdMarking(line)) {
                    return i;
                }
            }
        }
        return -1;
    }

    /**
     * A marked ad the user sees: no profile on screen (a promo, an ad card alone), or the ad comes before the
     * profile in the tree. The feed keeps the next card rendered under the current one and the top card comes first,
     * so an ad after the profile's header is the next card, and the profile is what is on screen.
     */
    private boolean markedAdOnTop(Screen screen) {
        if (!hasLegalAdMarking(screen)) {
            return false;
        }
        OptionalInt header = profileExtractor.headerNode(screen);
        return header.isEmpty() || firstAdNode(screen) < header.getAsInt();
    }

    /**
     * The feed keeps the next card under the current one, so an ad card on top still leaves a profile on screen.
     * The top card comes first in the tree: an ad card that comes before the profile's header, in a container that
     * does not hold the header, is what the user sees. A label on the profile card (someone working in advertising)
     * or a small banner is not.
     */
    private boolean adCardOnTop(Screen screen) {
        Optional<AdCard> ad = AdCard.find(screen);
        if (ad.isEmpty() || !ad.get().isCard(screen)) {
            return false;
        }
        OptionalInt header = profileExtractor.headerNode(screen);
        return header.isPresent() && ad.get().labelNode() < header.getAsInt()
                && screen.subtreeEnd(ad.get().root()) <= header.getAsInt();
    }

    public ScreenType classify(Screen screen) {
        if (!screen.isTwinby()) {
            return ScreenType.OTHER_APP;
        }
        if (isAdActivity(screen.request().activity())) {
            return ScreenType.AD;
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
        // The field's "Сообщение..." placeholder is not always visible as text: an input at the bottom of a screen
        // that is not a profile card is a chat too.
        if (screen.hasBottomInput() && profileExtractor.extract(screen).isEmpty()) {
            return ScreenType.CHAT;
        }
        // Before the paywall: a Premium promo with the legal ad marking is an ad, closed by its cross.
        if (markedAdOnTop(screen)) {
            return ScreenType.AD;
        }
        if (screen.countOf("Премиум", "подписк", "Безлимит", "Доступны в подписке", "Premium", "subscription") >= 2) {
            return ScreenType.PAYWALL;
        }
        if (adCardOnTop(screen)) {
            return ScreenType.AD;
        }
        if (profileExtractor.extract(screen).isPresent()) {
            return ScreenType.FEED;
        }
        // After FEED on purpose: a profile that mentions advertising is still a profile.
        if (hasAdLabel(screen)) {
            return ScreenType.AD;
        }
        if (screen.containsAny("Чаты", "Непрочитанные сообщения")) {
            return ScreenType.CHATS_LIST;
        }
        return ScreenType.UNKNOWN;
    }
}
