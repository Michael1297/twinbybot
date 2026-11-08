package io.github.michael1297.twinbybot.screen;

public enum ScreenType {
    FEED,
    FEED_EMPTY,
    MATCH,
    CHATS_LIST,
    CHAT,

    LIKES_LIMIT,
    ANOMALY_LIMIT,
    MESSAGE_RATE_LIMIT,
    BLOCKED,
    RESTRICTED,
    VERIFICATION,
    CAPTCHA,

    PAYWALL,
    /** Full-screen ad (ad SDK activity) or an ad card in the feed. */
    AD,
    /** Twinby's own pop-up over the feed ("Дайте знать о себе") that blocks swipes until it is closed. */
    POPUP,
    TECH_WORK,
    NO_CONNECTION,
    OTHER_APP,
    UNKNOWN
}
