package io.github.michael1297.twinbybot.observe;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import io.github.michael1297.twinbybot.ai.AdDetector;
import io.github.michael1297.twinbybot.ai.AiClient;
import io.github.michael1297.twinbybot.device.DeviceAction;
import io.github.michael1297.twinbybot.device.ObserveRequest;
import io.github.michael1297.twinbybot.device.ObserveResponse;
import io.github.michael1297.twinbybot.notify.Notifier;
import io.github.michael1297.twinbybot.policy.PolicyEngine;
import io.github.michael1297.twinbybot.screen.Screen;
import io.github.michael1297.twinbybot.screen.ScreenClassifier;
import io.github.michael1297.twinbybot.screen.ScreenType;

/**
 * Entry point for every observation from the phone: classify the screen, stop on limits and blocks,
 * otherwise hand over to the feed or chat advisor.
 * Not transactional on purpose: AI calls take seconds and SQLite has a single connection.
 */
@Service
public class ObserveService {

    private static final Logger log = LoggerFactory.getLogger(ObserveService.class);

    private final ScreenClassifier classifier;
    private final PolicyEngine policy;
    private final FeedAdvisor feed;
    private final ChatAdvisor chat;
    private final Notifier notifier;
    private final ScreenDumper dumper;
    private final AdAdvisor ads;
    private final AdDetector adDetector;
    private final PopupAdvisor popups;
    private final AiClient ai;

    public ObserveService(ScreenClassifier classifier, PolicyEngine policy, FeedAdvisor feed, ChatAdvisor chat,
            Notifier notifier, ScreenDumper dumper, AdAdvisor ads, AdDetector adDetector, PopupAdvisor popups,
            AiClient ai) {
        this.classifier = classifier;
        this.policy = policy;
        this.feed = feed;
        this.chat = chat;
        this.notifier = notifier;
        this.dumper = dumper;
        this.ads = ads;
        this.adDetector = adDetector;
        this.popups = popups;
        this.ai = ai;
    }

    /** Closing ads is part of auto mode: the phone must have both switches on. */
    private static boolean closesAds(ObserveRequest request) {
        return request.autoSwipe() && request.closeAds();
    }

    public ObserveResponse observe(ObserveRequest request) {
        policy.updateLimits(request.limits());
        Screen screen = new Screen(request);
        ScreenType type = classifier.classify(screen);
        // Rules could not place the screen, but it has a close button where ads keep theirs: ask the model.
        if (type == ScreenType.UNKNOWN && closesAds(request) && ads.findCloseButton(screen).isPresent()
                && adDetector.isAd(screen)) {
            type = ScreenType.AD;
        }
        // Twinby's pop-up over the feed (or over an ad) blocks it until closed; limit and block screens still win,
        // and a chat is left alone in case someone writes the same words.
        Optional<PopupAdvisor.Popup> popup = Optional.empty();
        if (type != ScreenType.OTHER_APP && type != ScreenType.CHAT && PolicyEngine.pauseFor(type).isEmpty()) {
            popup = popups.find(screen);
            if (popup.isPresent()) {
                type = ScreenType.POPUP;
            }
        }
        log.debug("device={} screen={}", request.deviceId(), type);
        dumper.dump(request, type);

        Optional<Duration> stopFor = PolicyEngine.pauseFor(type);
        if (stopFor.isPresent()) {
            boolean alreadyPaused = policy.currentPause().isPresent();
            policy.pause(type, stopFor.get());
            if (!alreadyPaused) {
                notifier.send("Бот на паузе", describe(type));
            }
            return ObserveResponse.of(type, status(request), List.of(DeviceAction.stop(describe(type))));
        }

        if (policy.currentPause().isPresent()) {
            return ObserveResponse.of(type, status(request), List.of());
        }

        // The mode this response is decided in, before a swipe below can use up the daily cap.
        String status = status(request);
        List<DeviceAction> actions = switch (type) {
            case FEED -> feed.advise(screen);
            case MATCH -> chat.onMatch(screen);
            case CHAT -> chat.onChat(screen);
            case PAYWALL -> request.autoSwipe() && policy.canAutoSwipe()
                    ? List.of(DeviceAction.gesture(DeviceAction.Type.BACK, policy.nextActionDelayMs(), "paywall"))
                    : List.of();
            case POPUP -> popups.advise(screen, popup.orElseThrow(), request.autoSwipe());
            case AD -> closesAds(request)
                    ? ads.advise(screen, ScreenClassifier.isAdActivity(request.activity()))
                    : List.of();
            // A feed card that is neither a readable profile nor an ad (no age in its header): skip it.
            case UNKNOWN -> FeedAdvisor.isFeedCard(screen) ? feed.skipUnreadable(screen) : List.of();
            default -> List.of();
        };
        return ObserveResponse.of(type, status, actions);
    }

    /**
     * Shown in the phone's status notification. The mode follows the phone's auto-swipe switch; the status also
     * says when the phone wants to swipe but cannot because today's cap is used up.
     */
    String status(ObserveRequest request) {
        String status = botStatus(request);
        // Without the model profiles are not scored, so the phone should say why nothing happens.
        return ai.pause().map(p -> status + "\n" + p).orElse(status);
    }

    private String botStatus(ObserveRequest request) {
        Optional<PolicyEngine.Pause> pause = policy.currentPause();
        if (pause.isPresent()) {
            PolicyEngine.Pause p = pause.get();
            return "paused: " + p.reason() + (p.until() == null ? " (until resumed)" : " until " + p.until());
        }
        if (!request.autoSwipe()) {
            return "copilot";
        }
        if (policy.autoLikesToday() >= policy.maxAutoLikesPerDay()) {
            return "auto-like: дневной лимит " + policy.maxAutoLikesPerDay() + " исчерпан, дальше подсказки";
        }
        return "auto-like";
    }

    static String describe(ScreenType type) {
        return switch (type) {
            case ANOMALY_LIMIT -> "Twinby: «Слишком много лайков». Пауза на 24 часа.";
            case LIKES_LIMIT -> "Лайки на сегодня закончились. Пауза на 12 часов.";
            case MESSAGE_RATE_LIMIT -> "Twinby просит реже отправлять сообщения. Пауза на час.";
            case BLOCKED -> "Аккаунт заблокирован. Бот остановлен до ручного возобновления.";
            case RESTRICTED -> "Аккаунт ограничен. Бот остановлен до ручного возобновления.";
            case VERIFICATION -> "Twinby просит пройти верификацию. Пройдите её сами и возобновите бота.";
            case CAPTCHA -> "Капча. Пройдите её сами и возобновите бота.";
            default -> type.name();
        };
    }
}
