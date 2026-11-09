package io.github.michael1297.twinbybot.observe;

import java.time.Clock;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import io.github.michael1297.twinbybot.device.DeviceAction;
import io.github.michael1297.twinbybot.device.UiNode;
import io.github.michael1297.twinbybot.policy.PolicyEngine;
import io.github.michael1297.twinbybot.screen.Screen;

/**
 * Twinby's own pop-ups over the feed ("Дайте о себе знать" and the like) block swipes until they are closed.
 * Known by their title ({@code twinby.popups.titles}), its words in any order; closed with their dismiss button
 * ("Не сейчас", "Возможно, позже", "Закрыть", a cross in the corner), and with Android's Back when that did not help.
 * Never taps the pop-up's action button. In copilot mode only a hint is shown.
 */
@Component
public class PopupAdvisor {

    /** A pop-up on screen: the node with its title and the node range of its container in the tree. */
    record Popup(String title, int titleNode, int from, int to, UiNode.Bounds bounds) {
    }

    private static final Logger log = LoggerFactory.getLogger(PopupAdvisor.class);

    /**
     * Dismiss buttons, best first: a refusal, then closing, then a plain acknowledgement. "Хорошо" / "ОК" are left out
     * on purpose: on such a pop-up they may well mean consent.
     */
    private static final List<Pattern> DISMISS = List.of(
            // Twinby 2.5.0 has "Не сейчас", "Позже", "Возможно, позже", "Приду позже", "Заполню позже".
            Pattern.compile("^(не сейчас|(\\p{L}+,? )?позже|в другой раз|в следующий раз|не надо|нет,? спасибо|нет|"
                    + "not now|(maybe )?later|no,? thanks)$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("^(закрыть|отмена|скрыть|пропустить|close|cancel|skip|[x×✕✖])$",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("^(понятно|got it)$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\d]+");
    /** Tries after which the user is told the pop-up does not close. */
    private static final int TRIES_BEFORE_NOTICE = 3;
    /** Same pop-up still there after this long: the previous try did not close it. */
    private static final long RETRY_MS = 10_000;

    private final PolicyEngine policy;
    private final Clock clock;
    private final List<String> titles;
    /** Each title's words, lower-case: a label holding all of them, in any order, carries the title. */
    private final List<Set<String>> titleWords;
    /** First try per pop-up (by its text), to switch from its button to Back when the button did not close it. */
    private final Map<Integer, Long> firstTry = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, Long> eldest) {
            return size() > 50;
        }
    };

    public PopupAdvisor(PolicyEngine policy, Clock clock,
            @Value("${twinby.popups.titles:Дайте о себе знать}") String[] titles) {
        this.policy = policy;
        this.clock = clock;
        this.titles = Arrays.stream(titles).map(String::strip).filter(t -> !t.isEmpty()).toList();
        this.titleWords = this.titles.stream().map(PopupAdvisor::words).toList();
    }

    public Optional<Popup> find(Screen screen) {
        List<UiNode> nodes = screen.nodes();
        for (int i = 0; i < nodes.size(); i++) {
            Set<String> label = words(nodes.get(i).label());
            for (int t = 0; t < titles.size(); t++) {
                if (!titleWords.get(t).isEmpty() && label.containsAll(titleWords.get(t))) {
                    return Optional.of(container(screen, i, titles.get(t)));
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Lower-case words, "ё" read as "е". The title is known by its words, not the exact phrase: the same pop-up was
     * described as "Дайте знать о себе", while Twinby 2.5.0 has "Дайте о себе знать".
     */
    static Set<String> words(String text) {
        Set<String> words = new HashSet<>();
        Matcher m = WORD.matcher(text.toLowerCase(Locale.ROOT).replace('ё', 'е'));
        while (m.find()) {
            words.add(m.group());
        }
        return words;
    }

    /** The closest ancestor that looks like a dialog or bottom sheet: wide, and not just a line of text. */
    private static Popup container(Screen screen, int titleNode, String title) {
        for (int p = screen.parentOf(titleNode); p >= 0; p = screen.parentOf(p)) {
            UiNode.Bounds b = screen.nodes().get(p).bounds();
            if (b != null && b.right() - b.left() >= screen.width() * 0.6
                    && b.bottom() - b.top() >= screen.height() * 0.12) {
                return new Popup(title, titleNode, p, screen.subtreeEnd(p), b);
            }
        }
        return new Popup(title, titleNode, 0, screen.nodes().size(), null);
    }

    public List<DeviceAction> advise(Screen screen, Popup popup, boolean autoSwipe) {
        int signature = screen.lines().hashCode();
        if (!autoSwipe) {
            return List.of(DeviceAction.notify("popup-hint:" + signature, "Окно Twinby мешает ленте",
                    "Закройте окно «" + popup.title() + "», иначе свайпы не работают."));
        }
        long attempt = clock.millis() / RETRY_MS;
        long first;
        synchronized (firstTry) {
            first = firstTry.computeIfAbsent(signature, s -> attempt);
        }
        Optional<UiNode> button = attempt == first ? dismissButton(screen, popup) : Optional.empty();
        if (button.isPresent()) {
            UiNode.Bounds b = button.get().bounds();
            log.info("Pop-up «{}»: tapping «{}» at {},{}", popup.title(), button.get().label().replace('\n', ' '),
                    b.centerX(), b.centerY());
            return List.of(DeviceAction.tap(b.centerX(), b.centerY(), policy.nextActionDelayMs(),
                    "popup-close:" + b.centerX() + "," + b.centerY() + ":" + attempt));
        }
        // No button, or the button did not close it: Back closes Flutter dialogs and bottom sheets.
        log.info("Pop-up «{}»: pressing Back{}", popup.title(), attempt == first ? " (no dismiss button)" : "");
        DeviceAction back = DeviceAction.gesture(DeviceAction.Type.BACK, policy.nextActionDelayMs(),
                "popup-back:" + attempt);
        if (attempt - first >= TRIES_BEFORE_NOTICE) {
            return List.of(back, DeviceAction.notify("popup-stuck:" + signature, "Окно Twinby не закрывается",
                    "Бот не смог закрыть «" + popup.title() + "». Закройте его сами; лог сервера покажет, что он "
                            + "пробовал."));
        }
        return List.of(back);
    }

    /**
     * A dismiss button inside the pop-up ("Не сейчас", "Позже", "Закрыть", …), otherwise a small unlabelled clickable
     * node in its top-right corner (a cross). Without a container found, only labelled buttons count.
     */
    static Optional<UiNode> dismissButton(Screen screen, Popup popup) {
        List<UiNode> nodes = screen.nodes();
        for (Pattern dismiss : DISMISS) {
            for (int i = popup.from(); i < popup.to(); i++) {
                UiNode node = nodes.get(i);
                if (node.bounds() != null && dismiss.matcher(node.label().strip().toLowerCase(Locale.ROOT)).matches()) {
                    return Optional.of(node);
                }
            }
        }
        UiNode.Bounds area = popup.bounds();
        if (area == null) {
            return Optional.empty();
        }
        UiNode best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (int i = popup.from(); i < popup.to(); i++) {
            UiNode node = nodes.get(i);
            UiNode.Bounds b = node.bounds();
            if (b == null || !node.clickable() || !node.label().isBlank()) {
                continue;
            }
            boolean small = b.right() - b.left() <= screen.width() * 0.15
                    && b.bottom() - b.top() <= screen.height() * 0.08;
            boolean corner = b.centerX() > area.left() + (area.right() - area.left()) * 0.7
                    && b.centerY() < area.top() + (area.bottom() - area.top()) * 0.3;
            int distance = Math.abs(b.centerY() - area.top()) + Math.abs(area.right() - b.centerX());
            if (small && corner && distance < bestDistance) {
                best = node;
                bestDistance = distance;
            }
        }
        return Optional.ofNullable(best);
    }
}
