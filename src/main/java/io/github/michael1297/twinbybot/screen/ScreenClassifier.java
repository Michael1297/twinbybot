package io.github.michael1297.twinbybot.screen;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

import io.github.michael1297.twinbybot.device.UiNode;
import io.github.michael1297.twinbybot.profile.ProfileExtractor;
import io.github.michael1297.twinbybot.text.Stems;

/**
 * Rule-based screen recognition. Order matters: blocking and limit screens win over everything,
 * because they are often shown as a sheet on top of the feed.
 * Russian markers are taken from the strings in Twinby 2.5.0; English ones are partly guessed.
 * Both need checking against real screen dumps.
 */
@Component
@RequiredArgsConstructor
public class ScreenClassifier {

    private final ProfileExtractor profileExtractor;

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
     * A marked ad with no profile on screen: a promo, or an ad card alone. With a profile, see {@link #adOnTop} and
     * {@link #hasAdCard}. A profile card (by its id) counts even when its header cannot be read: a profile that hides
     * its age is still a profile, and the marked ad is then the card under it.
     */
    private boolean markedAdOnTop(Screen screen) {
        return hasLegalAdMarking(screen) && profileExtractor.headerNode(screen).isEmpty()
                && ProfileExtractor.topProfileCard(screen).isEmpty();
    }

    /**
     * Which of the feed's two stacked cards is on top when a profile card and an ad card are both on screen: true for
     * the ad, false for the profile, empty when it cannot be told (an older client without resource ids, or cards
     * that look alike). Real screen dumps (Twinby 2.5.0): the card on top is drawn full size and can be tapped, the
     * one under it is inset by about 30 px on every side and cannot be tapped. Works whether or not the profile's
     * "Name, age" can be read.
     */
    Optional<Boolean> adOnTop(Screen screen) {
        List<UiNode> nodes = screen.nodes();
        OptionalInt profileCard = ProfileExtractor.topProfileCard(screen);
        if (profileCard.isEmpty()) {
            return Optional.empty();
        }
        Optional<AdCard> ad = AdCard.find(screen, profileExtractor.headerNode(screen)).filter(a -> a.isCard(screen));
        if (ad.isEmpty()) {
            return Optional.empty();
        }
        UiNode profile = nodes.get(profileCard.getAsInt());
        UiNode adNode = nodes.get(ad.get().root());
        long adArea = ProfileExtractor.area(ad.get().bounds());
        long profileArea = ProfileExtractor.area(profile.bounds());
        if (adArea != profileArea) {
            return Optional.of(adArea > profileArea);
        }
        if (adNode.clickable() != profile.clickable()) {
            return Optional.of(adNode.clickable());
        }
        return Optional.empty();
    }

    /**
     * A profile card is the card on top: there is one (by its id) and no ad card above it. Its header may be unreadable
     * (age hidden); such a card is skipped, never asked about as a possible ad.
     */
    public boolean profileCardOnTop(Screen screen) {
        return ProfileExtractor.topProfileCard(screen).isPresent() && !adOnTop(screen).orElse(false);
    }

    /**
     * Words of Twinby's Premium offer screen as stems ({@link Stems}), so any word form counts ("подписку",
     * "подпиской") and only whole words ("подписчиков" does not). A word whose forms stem apart ("безлимит" →
     * "безлим", "безлимитные" → "безлимитн"; Latin words are not stemmed) lists each form, and counts once.
     */
    private static final List<List<List<String>>> PAYWALL_WORDS = Stream.of(
                    List.of("премиум"), List.of("подписка"), List.of("безлимит", "безлимитный"),
                    List.of("доступны в подписке"), List.of("premium"), List.of("subscription", "subscriptions"))
            .map(forms -> forms.stream().map(Stems::of).toList())
            .toList();

    /**
     * How many words of the Premium offer are on screen outside the profile cards. A profile may write about Premium
     * ("твинби премиум списал у меня 895 рублей за подписку"), and the offer's Back would then be pressed over the feed
     * forever; the offer itself is drawn over the feed, not inside a card. A client without card ids: the whole screen.
     */
    static long paywallWords(Screen screen) {
        List<UiNode> nodes = screen.nodes();
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < nodes.size(); i++) {
            if (ProfileExtractor.PROFILE_CARD_ID.equalsIgnoreCase(nodes.get(i).idName())) {
                i = screen.subtreeEnd(i) - 1;
            } else {
                text.append(nodes.get(i).label()).append('\n');
            }
        }
        List<String> stems = Stems.of(text.toString());
        return PAYWALL_WORDS.stream()
                .filter(forms -> forms.stream().anyMatch(form -> Stems.containsPhrase(stems, form)))
                .count();
    }

    /**
     * An ad card next to a profile on screen: the feed keeps the next card rendered under the current one. Which one is
     * on top is told by {@link #adOnTop}; when it cannot be, the screen is a FEED screen: the profile is scored and
     * swiped, and when that swipe does not take, the ad was on top and is closed then (see ObserveService).
     */
    public boolean hasAdCard(Screen screen) {
        return hasAdCard(screen, profileExtractor.headerNode(screen));
    }

    /**
     * @param profileHeader the profile's "Name, age" node: the ad's container must not hold it, so a profile that
     *                      says "Реклама" (someone working in advertising) is not taken for an ad card
     */
    public static boolean hasAdCard(Screen screen, OptionalInt profileHeader) {
        return hasLegalAdMarking(screen)
                || AdCard.find(screen, profileHeader).filter(ad -> ad.isCard(screen)).isPresent();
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
        // The feed's two stacked cards, a profile and an ad (maybe a Premium promo): the one on top, by its size.
        boolean profile = profileExtractor.extract(screen).isPresent();
        Optional<Boolean> adTop = adOnTop(screen);
        if (adTop.isPresent()) {
            // A profile on top that cannot be read (age hidden) is UNKNOWN: the feed skips it.
            return adTop.get() ? ScreenType.AD : profile ? ScreenType.FEED : ScreenType.UNKNOWN;
        }
        // Before the paywall: a Premium promo with the legal ad marking is an ad, closed by its cross.
        if (markedAdOnTop(screen)) {
            return ScreenType.AD;
        }
        // Which card is on top cannot be told (no card ids): the profile goes first.
        if (profile && hasAdCard(screen)) {
            return ScreenType.FEED;
        }
        if (paywallWords(screen) >= 2) {
            return ScreenType.PAYWALL;
        }
        if (profile) {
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
