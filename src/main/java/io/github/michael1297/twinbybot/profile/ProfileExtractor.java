package io.github.michael1297.twinbybot.profile;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import io.github.michael1297.twinbybot.device.UiNode;
import io.github.michael1297.twinbybot.screen.AdCard;
import io.github.michael1297.twinbybot.screen.Screen;
import io.github.michael1297.twinbybot.screen.ScreenClassifier;

/**
 * Pulls name, age and bio out of the feed card's Semantics text.
 * The feed keeps the next card rendered under the current one, so the screen holds two profiles; only text from
 * the subtree of the card whose header ("Name, 27") is read first is used. Labels come from the strings shipped in
 * Twinby 2.5.0; they need checking against real dumps from a device.
 */
@Component
public class ProfileExtractor {

    /** First "Name, age" on screen: the node holding the age, and the line(s) that make up the header. */
    private record Header(int node, String name, int age, List<String> lines) {
    }

    private static final Pattern NAME_AGE =
            Pattern.compile("^(\\p{Lu}[\\p{L}\\- ]{0,30}?),?\\s+(\\d{2})(?:\\s+(?:лет|год|года))?$");
    private static final Pattern AGE_ONLY = Pattern.compile("^(\\d{2})\\s+(?:лет|год|года)$");
    private static final Pattern PERCENT = Pattern.compile("(\\d{1,3})\\s?%");
    /**
     * Lines that Twinby's nodes report as text but no person wrote: Flutter semantics identifiers
     * ({@code profileFeed-Button-Compatibility}, {@code navigationBar-Chat}) and long numeric ids at the top of a card.
     * Only the profile's text drops them; the screen keeps them, they tell a feed card.
     */
    private static final Pattern TECHNICAL = Pattern.compile("^([a-z][A-Za-z0-9]*(?:-[A-Z][A-Za-z0-9]*)+|\\d{15,})$");

    /** The button with Twinby's compatibility percentage next to it; read as the word it stands for. */
    static final String COMPATIBILITY_ID = "profileFeed-Button-Compatibility";
    static final String COMPATIBILITY = "Совместимость";

    private static final Pattern NOISE = Pattern.compile(
            "^(\\d{1,3}\\s?%|\\d+([.,]\\d+)?\\s?км.*|\\d{1,2}:\\d{2}|\\d+/\\d+|[^\\p{L}\\d]+)$");

    private static final Set<String> CHROME = Set.of(
            "лента", "лайки", "чаты", "профиль", "совместимость", "проверка совместимости", "интересы",
            "суперлайк", "поставить суперлайк", "лайк и дизлайк", "назад", "закрыть", "пропустить",
            "не сейчас", "позже", "продолжить", "готово", "профиль верифицирован");

    private static final int FINGERPRINT_BIO_CHARS = 300;

    public Optional<ProfileCard> extract(Screen screen) {
        // Nodes holding an age: one per profile card on screen.
        List<Integer> anchors = new ArrayList<>();
        OptionalInt topCard = topProfileCard(screen);
        Header header = header(screen, topCard, anchors);
        if (header == null) {
            return Optional.empty();
        }

        List<String> cardLines = readable(topCard.isPresent() ? subtreeLines(screen, topCard.getAsInt())
                : cardLines(screen, header, anchors));
        List<String> headerLines = new ArrayList<>(header.lines());
        List<String> bioLines = new ArrayList<>();
        for (String line : cardLines) {
            if (headerLines.remove(line)) {
                continue;
            }
            if (!CHROME.contains(line.toLowerCase(Locale.ROOT)) && !NOISE.matcher(line).matches()) {
                bioLines.add(line);
            }
        }
        String bio = String.join("\n", bioLines);
        Integer compatibility = compatibility(cardLines);
        if (compatibility == null) {
            compatibility = compatibility(readable(screen.lines()));
        }
        return Optional.of(new ProfileCard(header.name(), header.age(), bio, compatibility,
                String.join("\n", cardLines), fingerprint(header.name(), header.age(), bio)));
    }

    /**
     * Card lines as a person reads them: the compatibility button's identifier becomes "Совместимость" (so the
     * percentage next to it is found and shown), other technical lines are dropped.
     */
    static List<String> readable(List<String> lines) {
        return lines.stream()
                .map(line -> COMPATIBILITY_ID.equalsIgnoreCase(line.strip()) ? COMPATIBILITY : line)
                .filter(line -> !TECHNICAL.matcher(line.strip()).matches())
                .toList();
    }

    /** {@link #readable(List)} for a stored card text: profiles saved before it still hold the identifiers. */
    public static String readable(String text) {
        return text == null ? null : String.join("\n", readable(text.lines().toList()));
    }

    /** A stored bio without technical lines; such a bio holds the identifier alone, its percentage was left out. */
    public static String readableBio(String bio) {
        return bio == null ? null : bio.lines()
                .filter(line -> !TECHNICAL.matcher(line.strip()).matches())
                .collect(Collectors.joining("\n"));
    }

    /** Index of the node with the profile's "Name, age" (in the top profile card when cards are known), if any. */
    public OptionalInt headerNode(Screen screen) {
        Header header = header(screen, topProfileCard(screen), new ArrayList<>());
        return header == null ? OptionalInt.empty() : OptionalInt.of(header.node());
    }

    /** Flutter's semantics identifier of a profile's feed card, reported as its resource id. */
    public static final String PROFILE_CARD_ID = "profileFeed-ProfileCard";

    /**
     * The profile card on top, when the client reports resource ids: of the nodes {@value #PROFILE_CARD_ID} (the feed
     * keeps the next card under the current one), the larger one, then the one that can be tapped. Real dumps: the top
     * card is drawn full size and is clickable, the one under it is inset by about 30 px and is not.
     */
    public static OptionalInt topProfileCard(Screen screen) {
        List<UiNode> nodes = screen.nodes();
        int best = -1;
        for (int i = 0; i < nodes.size(); i++) {
            UiNode node = nodes.get(i);
            if (!PROFILE_CARD_ID.equals(node.idName()) || node.bounds() == null) {
                continue;
            }
            if (best < 0 || area(node.bounds()) > area(nodes.get(best).bounds())
                    || (area(node.bounds()) == area(nodes.get(best).bounds()) && node.clickable()
                    && !nodes.get(best).clickable())) {
                best = i;
            }
        }
        return best < 0 ? OptionalInt.empty() : OptionalInt.of(best);
    }

    public static long area(UiNode.Bounds b) {
        return (long) Math.max(0, b.right() - b.left()) * Math.max(0, b.bottom() - b.top());
    }

    /**
     * The first "Name, age" on screen — inside the top profile card when there is one: a card whose age is hidden then
     * has no header, rather than borrowing the one of the card under it. Fills {@code anchors} with every node that
     * holds an age.
     */
    private Header header(Screen screen, OptionalInt topCard, List<Integer> anchors) {
        List<UiNode> nodes = screen.nodes();
        int from = topCard.orElse(0);
        int to = topCard.isPresent() ? screen.subtreeEnd(topCard.getAsInt()) : nodes.size();
        Header header = null;
        for (int i = from; i < to; i++) {
            List<String> lines = Screen.linesOf(nodes.get(i));
            for (int k = 0; k < lines.size(); k++) {
                String line = lines.get(k);
                Matcher nameAge = NAME_AGE.matcher(line);
                Matcher ageOnly = AGE_ONLY.matcher(line);
                if (nameAge.matches()) {
                    anchors.add(i);
                    if (header == null) {
                        header = new Header(i, nameAge.group(1).strip(), Integer.parseInt(nameAge.group(2)),
                                List.of(line));
                    }
                    break;
                }
                if (ageOnly.matches()) {
                    anchors.add(i);
                    String nameLine = lineBefore(nodes, i, k);
                    if (header == null && nameLine != null && isNameLike(nameLine)) {
                        header = new Header(i, nameLine, Integer.parseInt(ageOnly.group(1)), List.of(nameLine, line));
                    }
                    break;
                }
            }
        }
        return header;
    }

    /** Text of the profile card's own subtree. */
    private static List<String> subtreeLines(Screen screen, int card) {
        List<String> lines = new ArrayList<>();
        for (int i = card; i < screen.subtreeEnd(card); i++) {
            lines.addAll(Screen.linesOf(screen.nodes().get(i)));
        }
        return lines;
    }

    /**
     * Text of the header's card when the client reports no card ids. With the full tree: climb from the header while
     * the parent's subtree still holds no other profile. Without it (older clients sent only text nodes): from the header to the next profile.
     */
    private static List<String> cardLines(Screen screen, Header header, List<Integer> anchors) {
        int from = header.node();
        int to;
        if (screen.parentOf(from) < 0) {
            to = anchors.stream().filter(a -> a > header.node()).findFirst().orElse(screen.nodes().size());
        } else {
            int card = from;
            while (screen.parentOf(card) >= 0 && anchorsIn(screen, screen.parentOf(card), anchors) <= 1) {
                card = screen.parentOf(card);
            }
            from = card;
            to = screen.subtreeEnd(card);
        }
        // The next card may be an ad: its text is not the profile's, and it changes as ads rotate.
        to = Math.min(to, adStart(screen, header.node()));
        // An ad card may also come before the header (the card underneath is painted, and listed, first).
        int[] ad = adCardBefore(screen, header.node());
        List<String> lines = new ArrayList<>();
        for (int i = from; i < to; i++) {
            if (i < ad[0] || i >= ad[1]) {
                lines.addAll(Screen.linesOf(screen.nodes().get(i)));
            }
        }
        return lines;
    }

    /**
     * Node range {@code [from, to)} of an ad card that comes before the header in the tree, in its own container
     * that does not hold the header; an empty range when there is none. Only a marked or card-sized ad: a profile line
     * that says "Реклама" (someone working in advertising) has no such container.
     */
    private static int[] adCardBefore(Screen screen, int header) {
        Optional<AdCard> ad = AdCard.find(screen, OptionalInt.of(header));
        if (ad.isEmpty() || ad.get().bounds() == null || ad.get().labelNode() > header) {
            return new int[] {0, 0};
        }
        int root = ad.get().root();
        int end = screen.subtreeEnd(root);
        if (end > header || !(ScreenClassifier.hasLegalAdMarking(screen) || ad.get().isCard(screen))) {
            return new int[] {0, 0};
        }
        return new int[] {root, end};
    }

    /**
     * Where an ad after the header begins: its own container (which may start with the advertiser's name), or the
     * node with its label or marking. Only when the screen carries the legal ad marking or a card-sized ad (Yandex's
     * card has no erid), so a profile whose text says "Реклама" (someone working in advertising) keeps its bio.
     */
    private static int adStart(Screen screen, int header) {
        int first = ScreenClassifier.firstAdNode(screen);
        if (first <= header || !ScreenClassifier.hasAdCard(screen, OptionalInt.of(header))) {
            return screen.nodes().size();
        }
        Optional<AdCard> ad = AdCard.find(screen, OptionalInt.of(header));
        if (ad.isPresent() && ad.get().labelNode() > header && ad.get().root() > header) {
            return Math.min(first, ad.get().root());
        }
        return first;
    }

    private static long anchorsIn(Screen screen, int subtreeRoot, List<Integer> anchors) {
        int end = screen.subtreeEnd(subtreeRoot);
        return anchors.stream().filter(a -> a >= subtreeRoot && a < end).count();
    }

    /** The line just before line {@code k} of node {@code i}: in the same node, or the last line of a text node above. */
    private static String lineBefore(List<UiNode> nodes, int i, int k) {
        if (k > 0) {
            return Screen.linesOf(nodes.get(i)).get(k - 1);
        }
        for (int j = i - 1; j >= 0; j--) {
            List<String> lines = Screen.linesOf(nodes.get(j));
            if (!lines.isEmpty()) {
                return lines.get(lines.size() - 1);
            }
        }
        return null;
    }

    private static boolean isNameLike(String line) {
        return line.length() <= 30 && Character.isUpperCase(line.charAt(0)) && line.chars().noneMatch(Character::isDigit)
                && !CHROME.contains(line.toLowerCase(Locale.ROOT));
    }

    private static Integer compatibility(List<String> lines) {
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).toLowerCase(Locale.ROOT).contains("совместимост")) {
                for (int j = Math.max(0, i - 1); j <= Math.min(lines.size() - 1, i + 1); j++) {
                    Matcher m = PERCENT.matcher(lines.get(j));
                    if (m.find()) {
                        return Integer.valueOf(m.group(1));
                    }
                }
            }
        }
        return null;
    }

    static String fingerprint(String name, Integer age, String bio) {
        String normalizedBio = StringUtils.left(bio.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip(), FINGERPRINT_BIO_CHARS);
        return DigestUtils.sha256Hex(name.toLowerCase(Locale.ROOT) + "|" + age + "|" + normalizedBio);
    }
}
