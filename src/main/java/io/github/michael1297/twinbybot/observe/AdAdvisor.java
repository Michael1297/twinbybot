package io.github.michael1297.twinbybot.observe;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import io.github.michael1297.twinbybot.ai.AdCloseFinder;
import io.github.michael1297.twinbybot.device.DeviceAction;
import io.github.michael1297.twinbybot.device.UiNode;
import io.github.michael1297.twinbybot.policy.PolicyEngine;
import io.github.michael1297.twinbybot.profile.ProfileExtractor;
import io.github.michael1297.twinbybot.screen.AdCard;
import io.github.michael1297.twinbybot.screen.Screen;
import io.github.michael1297.twinbybot.screen.ScreenClassifier;

/**
 * Closes ads for a phone in auto-swipe mode that asked for it by tapping the ad's close button. The button is looked
 * for in the ad's own top-right corner (the card's, for an ad in the feed; the screen's, for a full-screen ad): by
 * its label first, then as a small unlabelled button or icon. When the rules find nothing, the model picks the node.
 * Swiping a feed ad away is only a fallback that is off by default ({@code twinby.ads.swipe-fallback}).
 */
@Component
public class AdAdvisor {

    /**
     * Center of the close button, in screen pixels.
     *
     * @param how  what found it, for the log: "label", "button", "icon" or "ai"
     * @param node index of the node in the observation
     */
    public record CloseButton(int x, int y, String how, int node) {
    }

    /**
     * Where the ad is: on screen, in pixels, and in the tree, as node indexes {@code [fromNode, toNode)}. For an ad in
     * the feed the close button must be one of the ad's own nodes, so Twinby's top bar (notifications, filters) and
     * the profile under it are never candidates even when they sit in the same corner of the screen.
     */
    record Area(int left, int top, int right, int bottom, int fromNode, int toNode) {

        Area(int left, int top, int right, int bottom) {
            this(left, top, right, bottom, 0, Integer.MAX_VALUE);
        }

        boolean includes(int node) {
            return node >= fromNode && node < toNode;
        }

        int width() {
            return right - left;
        }

        int height() {
            return bottom - top;
        }

        boolean holds(UiNode.Bounds b) {
            return b.centerX() >= left && b.centerX() <= right && b.centerY() >= top && b.centerY() <= bottom;
        }

        /** In the area's top-right corner: right 40%, top 30%. */
        boolean inCorner(UiNode.Bounds b) {
            return b.centerX() > left + width() * 0.6 && b.centerY() < top + height() * 0.3;
        }

        /** Distance from the area's top-right corner, to prefer the button closest to it. */
        int cornerDistance(UiNode.Bounds b) {
            return Math.abs(b.centerY() - top) + Math.abs(right - b.centerX());
        }
    }

    private static final Logger log = LoggerFactory.getLogger(AdAdvisor.class);

    private static final Pattern CLOSE_LABEL = Pattern.compile(
            "^(закрыть.*|скрыть.*|close.*|.*close button|dismiss.*|skip.*|пропустить.*|крестик.*|отмена|cancel"
                    + "|[x×✕✖✗✘╳⨯❌])$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Twinby's own offers to remove ads with a subscription: they open a paywall, not close the ad. */
    private static final Pattern PAID_REMOVAL = Pattern.compile(
            ".*(премиум|premium|подписк|без рекламы|отключить рекламу|remove ads|no ads|ad-free).*",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final int RANK_LABEL = 0;
    private static final int RANK_BUTTON = 1;
    private static final int RANK_ICON = 2;
    private static final String[] HOW = {"label", "button", "icon"};
    /** Same ad still on screen after this long: try again (the close button may appear after a countdown). */
    private static final long RETRY_MS = 15_000;
    private static final int MAX_AI_CANDIDATES = 40;
    /** Lines that end an ad block: its legal details and its call to action. */
    private static final Pattern AD_TAIL = Pattern.compile("^(подробнее|узнать больше|перейти.*|установить.*|"
            + "заказать.*|купить.*|подключить.*|свайпнуть.*|learn more|install.*|more)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Twinby's own hint on feed ads that have no cross: "Свайпнуть вправо" — the ad goes away with that swipe. */
    private static final Pattern SWIPE_HINT = Pattern.compile(
            "^(свайп\\p{L}*|смахн\\p{L}*|swipe)\\s+(вправо|влево|right|left)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Buttons of Twinby's top bar on the feed; the bar's bottom is where the feed card starts. */
    private static final Pattern TOP_BAR = Pattern.compile("^(фильтры|filters)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final int BAND_BEFORE = 3;
    private static final int BAND_AFTER = 20;
    /**
     * The button of an ad's menu ("⋮", "Ещё", "More options") where other ads have their cross: such ads go away
     * with a swipe, and tapping it only opens the menu.
     */
    private static final Pattern MENU_LABEL = Pattern.compile(
            "^(⋮|︙|⋯|…|\\.{3}|•••|ещё|еще|меню|опции|параметры|дополнительно|ещё действия|другие действия|"
                    + "more|more options|options|menu|ad options)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Items of an ad's open menu. Two of them on screen mean the menu is open, not just a "report" button. */
    private static final List<Pattern> MENU_ITEMS = List.of(
            Pattern.compile("^(пожаловаться|report).*$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("^(скрыть|hide).*$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("^(почему (я вижу|мне показ)|why (am i seeing|this ad)).*$",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("^((мне )?не интересно|not interested).*$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("^(о рекламодателе|об объявлении|about this ad).*$",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
    /** How many retry windows (15 s each) a tap that did not close an ad is remembered. */
    private static final long TAP_MEMORY_WINDOWS = 4;
    /** After Back closed an ad's menu, the ad seen within this long is swiped. */
    private static final long MENU_FOLLOW_UP_MS = 30_000;

    private final PolicyEngine policy;
    private final Clock clock;
    private final AdCloseFinder aiFinder;
    private final ProfileExtractor profiles;
    private final boolean swipeFallback;
    /** Ads already written to the log as "no close button", so a lingering ad is logged once. */
    private final Set<Integer> reported = new LinkedHashSet<>();
    /** Feed ads whose corner button was tapped, by their text, with the retry window of the tap. */
    private final Map<Integer, Long> tapped = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, Long> eldest) {
            return size() > 100;
        }
    };
    /** When Back last closed an ad's menu that a tap had opened; 0 for never. */
    private volatile long menuClosedAt = 0;

    public AdAdvisor(PolicyEngine policy, Clock clock, AdCloseFinder aiFinder, ProfileExtractor profiles,
            @Value("${twinby.ads.swipe-fallback:false}") boolean swipeFallback) {
        this.policy = policy;
        this.clock = clock;
        this.aiFinder = aiFinder;
        this.profiles = profiles;
        this.swipeFallback = swipeFallback;
    }

    public List<DeviceAction> advise(Screen screen, boolean adActivity) {
        long attempt = clock.millis() / RETRY_MS;
        Area area = adArea(screen, adActivity);
        if (!adActivity) {
            Optional<List<DeviceAction>> swipe = swipeInsteadOfTap(screen, area, attempt);
            if (swipe.isPresent()) {
                return swipe.get();
            }
        }
        Optional<CloseButton> close = findCloseButton(screen, area, RANK_ICON);
        if (close.isEmpty() && !adActivity) {
            // No cross by the rules, but Twinby says how this ad is dismissed: trust that over a guess by the model.
            Optional<DeviceAction.Type> swipe = swipeHint(screen);
            if (swipe.isPresent()) {
                log.info("Ad: no close button, swiping {} as the ad's hint says; ad area {}",
                        swipe.get() == DeviceAction.Type.SWIPE_RIGHT ? "right" : "left", area);
                return List.of(DeviceAction.gesture(swipe.get(), policy.nextActionDelayMs(),
                        "ad-swipe-hint:" + attempt));
            }
        }
        if (close.isEmpty()) {
            close = askModel(screen, area);
        }
        if (close.isPresent()) {
            CloseButton b = close.get();
            if (!adActivity && !"label".equals(b.how())
                    && IconShape.of(screen, screen.nodes().get(b.node()).bounds()) == IconShape.Shape.DOTS) {
                return swipe(screen, attempt, "its corner icon " + describe(screen, b.node())
                        + " is a ⋮ menu on the screenshot, not a cross");
            }
            if (!adActivity) {
                synchronized (tapped) {
                    tapped.putIfAbsent(adKey(screen, area), attempt);
                }
            }
            log.info("Ad: tapping the close button at {},{} (found by {}): {}; ad area {}", b.x(), b.y(), b.how(),
                    describe(screen, b.node()), area);
            return List.of(DeviceAction.tap(b.x(), b.y(), policy.nextActionDelayMs(),
                    "ad-close:" + b.x() + "," + b.y() + ":" + attempt));
        }
        int signature = screen.lines().hashCode();
        logOnce(screen, area, signature);
        if (adActivity) {
            // Full-screen ad without a close button yet (countdown): wait for the next observation.
            return List.of();
        }
        if (swipeFallback) {
            return List.of(DeviceAction.gesture(DeviceAction.Type.SWIPE_LEFT, policy.nextActionDelayMs(),
                    "ad-swipe:" + attempt));
        }
        return List.of(DeviceAction.notify("ad-noclose:" + signature, "Реклама: крестик не найден",
                "Закройте её сами. Чтобы бот научился её закрывать, включите на сервере TWINBY_DUMP_SCREENS=true "
                        + "и пришлите файл из папки dumps с AD в имени."));
    }

    /**
     * Feed ads with a "⋮" menu instead of a cross are swiped away: when the menu is labelled so, when a tap on the
     * corner opened the menu (it is closed with Back first), or when a tap on the corner did not close the ad.
     */
    private Optional<List<DeviceAction>> swipeInsteadOfTap(Screen screen, Area area, long attempt) {
        if (isMenuOpen(screen)) {
            menuClosedAt = clock.millis();
            log.info("Ad: its menu is open (the corner button was a ⋮ menu): pressing Back, then swiping the ad");
            return Optional.of(List.of(DeviceAction.gesture(DeviceAction.Type.BACK, policy.nextActionDelayMs(),
                    "ad-menu-back:" + attempt)));
        }
        if (menuClosedAt > 0 && clock.millis() - menuClosedAt < MENU_FOLLOW_UP_MS) {
            return Optional.of(swipe(screen, attempt, "a tap on its corner opened its menu"));
        }
        Optional<UiNode> menu = menuButton(screen, area);
        if (menu.isPresent()) {
            return Optional.of(swipe(screen, attempt, "it has a menu button «"
                    + menu.get().label().replace('\n', ' ') + "» instead of a cross"));
        }
        Long tappedAt;
        synchronized (tapped) {
            tappedAt = tapped.get(adKey(screen, area));
        }
        // A tap in an earlier window that left the ad on screen; the same ad shown again much later is tapped anew.
        if (tappedAt != null && tappedAt < attempt && attempt - tappedAt <= TAP_MEMORY_WINDOWS) {
            return Optional.of(swipe(screen, attempt, "a tap on its corner did not close it"));
        }
        return Optional.empty();
    }

    /** Swipes the ad away: in the direction of Twinby's hint, otherwise to the left. */
    private List<DeviceAction> swipe(Screen screen, long attempt, String why) {
        menuClosedAt = 0;
        DeviceAction.Type direction = swipeHint(screen).orElse(DeviceAction.Type.SWIPE_LEFT);
        log.info("Ad: swiping {} because {}", direction == DeviceAction.Type.SWIPE_RIGHT ? "right" : "left", why);
        return List.of(DeviceAction.gesture(direction, policy.nextActionDelayMs(), "ad-swipe:" + attempt));
    }

    static boolean isMenuOpen(Screen screen) {
        long items = MENU_ITEMS.stream()
                .filter(item -> screen.lines().stream().anyMatch(line -> item.matcher(line).matches()))
                .count();
        return items >= 2;
    }

    /** A small node in the ad labelled as a menu ("⋮", "Ещё", "More options"). */
    static Optional<UiNode> menuButton(Screen screen, Area area) {
        List<UiNode> nodes = screen.nodes();
        for (int i = 0; i < nodes.size(); i++) {
            UiNode node = nodes.get(i);
            UiNode.Bounds b = node.bounds();
            if (area.includes(i) && isUsable(b) && area.holds(b)
                    && b.right() - b.left() <= screen.width() * 0.25 && b.bottom() - b.top() <= screen.height() * 0.12
                    && MENU_LABEL.matcher(node.label().strip()).matches()) {
                return Optional.of(node);
            }
        }
        return Optional.empty();
    }

    /** The ad by its own text, to know it again on the next observation. */
    private static int adKey(Screen screen, Area area) {
        List<String> lines = new ArrayList<>();
        List<UiNode> nodes = screen.nodes();
        for (int i = 0; i < nodes.size(); i++) {
            UiNode.Bounds b = nodes.get(i).bounds();
            if (area.includes(i) && isUsable(b) && area.holds(b)) {
                lines.addAll(Screen.linesOf(nodes.get(i)));
            }
        }
        return lines.hashCode();
    }

    /** The direction from a "Свайпнуть вправо / влево" line on screen, if Twinby shows one. */
    static Optional<DeviceAction.Type> swipeHint(Screen screen) {
        for (String line : screen.lines()) {
            Matcher m = SWIPE_HINT.matcher(line);
            if (m.matches()) {
                String direction = m.group(2).toLowerCase(Locale.ROOT);
                return Optional.of(direction.equals("вправо") || direction.equals("right")
                        ? DeviceAction.Type.SWIPE_RIGHT : DeviceAction.Type.SWIPE_LEFT);
            }
        }
        return Optional.empty();
    }

    /** Rules only, anywhere in the screen's top-right corner: whether an unrecognised screen may be an ad. */
    public Optional<CloseButton> findCloseButton(Screen screen) {
        return findCloseButton(screen, fullScreen(screen), RANK_BUTTON);
    }

    /**
     * For an ad in the feed: the ad's own container (also when Twinby puts it inside the profile card), or, when it
     * has none, the band of nodes around the sponsored label down to the advertiser's details. Never the whole screen,
     * where the top-right corner holds Twinby's own buttons. For a full-screen ad: the whole screen.
     */
    Area adArea(Screen screen, boolean adActivity) {
        if (adActivity) {
            return fullScreen(screen);
        }
        return withoutTwinbyBars(screen, feedAdArea(screen));
    }

    private Area feedAdArea(Screen screen) {
        Optional<AdCard> card = AdCard.find(screen, profiles.headerNode(screen));
        if (card.isEmpty()) {
            return fullScreen(screen);
        }
        int root = card.get().root();
        if (card.get().bounds() != null) {
            UiNode.Bounds b = card.get().bounds();
            return new Area(b.left(), b.top(), b.right(), b.bottom(), root, screen.subtreeEnd(root));
        }
        return labelBand(screen, card.get().labelNode());
    }

    /**
     * A card-sized ad in the feed often has no container of its own in the tree, and the one found is the whole page:
     * Twinby's top bar ("Фильтры" on the left, the notification bell on the right) and its bottom tabs included. The
     * bell then sits exactly in the area's top-right corner. Cut the area to below the top bar and above the tabs.
     */
    static Area withoutTwinbyBars(Screen screen, Area area) {
        int top = area.top();
        int bottom = area.bottom();
        for (UiNode node : screen.nodes()) {
            UiNode.Bounds b = node.bounds();
            if (!isUsable(b)) {
                continue;
            }
            String label = node.label().strip().toLowerCase(Locale.ROOT);
            if (TOP_BAR.matcher(label).matches() && b.bottom() <= screen.height() * 0.2) {
                top = Math.max(top, b.bottom());
            }
            if ((label.contains("navigationbar-") || label.matches("(?s).*вкладка \\d+ из \\d+.*"))
                    && b.top() >= screen.height() * 0.7) {
                bottom = Math.min(bottom, b.top());
            }
        }
        if (bottom - top < screen.height() * 0.1 || (top == area.top() && bottom == area.bottom())) {
            return area;
        }
        return new Area(area.left(), top, area.right(), bottom, area.fromNode(), area.toNode());
    }

    /**
     * The ad's nodes when they are siblings of the profile's: a few nodes before the label (the advertiser's name and
     * maybe the cross) to the last legal detail or call-to-action line after it, the full width of the screen.
     */
    private static Area labelBand(Screen screen, int label) {
        List<UiNode> nodes = screen.nodes();
        int last = label;
        for (int i = label + 1; i < nodes.size() && i <= label + BAND_AFTER; i++) {
            String text = nodes.get(i).label().toLowerCase(Locale.ROOT);
            if (text.contains("navigationbar-") || text.matches("(?s).*вкладка \\d+ из \\d+.*")) {
                break;
            }
            for (String line : Screen.linesOf(nodes.get(i))) {
                if (ScreenClassifier.isAdMarking(line) || AD_TAIL.matcher(line).matches()) {
                    last = i;
                }
            }
        }
        // A few nodes before the label (the advertiser's name, maybe the cross), but only those level with it or just
        // above: anything higher belongs to the card before the ad.
        int from = label;
        UiNode.Bounds labelBounds = nodes.get(label).bounds();
        while (from > 0 && from > label - BAND_BEFORE && isUsable(labelBounds)) {
            UiNode.Bounds b = nodes.get(from - 1).bounds();
            if (!isUsable(b) || b.top() < labelBounds.top() - screen.height() * 0.1) {
                break;
            }
            from--;
        }
        int to = last == label ? Math.min(nodes.size(), label + 8) : last + 1;
        int top = Integer.MAX_VALUE;
        int bottom = Integer.MIN_VALUE;
        for (int i = from; i < to; i++) {
            UiNode.Bounds b = nodes.get(i).bounds();
            if (isUsable(b)) {
                top = Math.min(top, b.top());
                bottom = Math.max(bottom, b.bottom());
            }
        }
        if (top >= bottom) {
            return fullScreen(screen);
        }
        return new Area(0, top, screen.width(), bottom, from, to);
    }

    private static Area fullScreen(Screen screen) {
        return new Area(0, 0, screen.width(), screen.height());
    }

    /**
     * Best candidate up to {@code maxRank}: a node labelled "close"/"✕"/"скрыть"/"skip" anywhere in the ad, then a
     * small clickable node without text in its top-right corner, then a small square unlabelled image there
     * (ad SDKs often draw the cross as an image inside a clickable parent).
     */
    static Optional<CloseButton> findCloseButton(Screen screen, Area area, int maxRank) {
        int width = screen.width();
        int height = screen.height();
        if (width <= 0 || height <= 0 || area.width() <= 0 || area.height() <= 0) {
            return Optional.empty();
        }
        int best = -1;
        int bestRank = 0;
        long bestScore = Long.MAX_VALUE;
        List<UiNode> nodes = screen.nodes();
        for (int i = 0; i < nodes.size(); i++) {
            UiNode node = nodes.get(i);
            UiNode.Bounds b = node.bounds();
            if (!area.includes(i) || !isUsable(b) || !area.holds(b)) {
                continue;
            }
            int w = b.right() - b.left();
            int h = b.bottom() - b.top();
            String label = node.label().strip().toLowerCase(Locale.ROOT);
            int rank;
            if (!label.isEmpty()) {
                if (!CLOSE_LABEL.matcher(label).matches() || PAID_REMOVAL.matcher(label).matches()
                        || w > width * 0.6 || h > height * 0.15) {
                    continue;
                }
                rank = RANK_LABEL;
            } else if (!area.inCorner(b)) {
                continue;
            } else if (node.clickable() && w <= width * 0.25 && h <= height * 0.12) {
                rank = RANK_BUTTON;
            } else if (w <= width * 0.15 && h <= height * 0.08 && w * 2 >= h && h * 2 >= w) {
                rank = RANK_ICON;
            } else {
                continue;
            }
            if (rank > maxRank) {
                continue;
            }
            long score = rank * 1_000_000L + area.cornerDistance(b);
            if (score < bestScore) {
                bestScore = score;
                bestRank = rank;
                best = i;
            }
        }
        if (best < 0) {
            return Optional.empty();
        }
        UiNode.Bounds b = nodes.get(best).bounds();
        return Optional.of(new CloseButton(b.centerX(), b.centerY(), HOW[bestRank], best));
    }

    private Optional<CloseButton> askModel(Screen screen, Area area) {
        List<Integer> candidates = candidates(screen, area);
        OptionalInt chosen = aiFinder.find(screen, candidates);
        if (chosen.isEmpty()) {
            return Optional.empty();
        }
        UiNode.Bounds b = screen.nodes().get(chosen.getAsInt()).bounds();
        return Optional.of(new CloseButton(b.centerX(), b.centerY(), "ai", chosen.getAsInt()));
    }

    /**
     * Smaller nodes inside the ad, closest to its top-right corner first. When the ad's container is unknown (the
     * whole screen), closest to the sponsored label first: the cross sits next to it.
     */
    private static List<Integer> candidates(Screen screen, Area area) {
        List<Integer> result = new ArrayList<>();
        List<UiNode> nodes = screen.nodes();
        for (int i = 0; i < nodes.size(); i++) {
            UiNode.Bounds b = nodes.get(i).bounds();
            if (area.includes(i) && isUsable(b) && area.holds(b) && b.right() - b.left() <= area.width() * 0.5
                    && b.bottom() - b.top() <= area.height() * 0.3) {
                result.add(i);
            }
        }
        Optional<AdCard> ad = area.equals(fullScreen(screen)) ? AdCard.find(screen) : Optional.empty();
        UiNode.Bounds label = ad.map(a -> nodes.get(a.labelNode()).bounds()).filter(AdAdvisor::isUsable)
                .orElse(null);
        if (label != null) {
            result.sort(Comparator.comparingInt(i -> Math.abs(nodes.get(i).bounds().centerX() - label.centerX())
                    + Math.abs(nodes.get(i).bounds().centerY() - label.centerY())));
        } else {
            result.sort(Comparator.comparingInt(i -> area.cornerDistance(nodes.get(i).bounds())));
        }
        return result.size() > MAX_AI_CANDIDATES ? new ArrayList<>(result.subList(0, MAX_AI_CANDIDATES)) : result;
    }

    private static boolean isUsable(UiNode.Bounds b) {
        return b != null && b.right() > b.left() && b.bottom() > b.top();
    }

    /** One node for the log: {@code #12 android.view.View «label» [l,t,r,b] clickable}. */
    private static String describe(Screen screen, int index) {
        UiNode node = screen.nodes().get(index);
        UiNode.Bounds b = node.bounds();
        return "#" + index + " " + node.className() + " «" + node.label().replace('\n', ' ') + "» [" + b.left() + ","
                + b.top() + "," + b.right() + "," + b.bottom() + "]" + (node.clickable() ? " clickable" : "");
    }

    /** What the ad looked like, so the rules can be tuned from the server log. */
    private void logOnce(Screen screen, Area area, int signature) {
        synchronized (reported) {
            if (!reported.add(signature)) {
                return;
            }
            if (reported.size() > 100) {
                reported.remove(reported.iterator().next());
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i : candidates(screen, area)) {
            sb.append("\n  ").append(describe(screen, i));
        }
        log.info("Ad: no close button found in {} (screen {}x{}); nodes near its top-right corner:{}", area,
                screen.width(), screen.height(), sb);
    }
}
