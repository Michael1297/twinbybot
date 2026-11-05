package io.github.michael1297.twinbybot.ai;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import io.github.michael1297.twinbybot.config.BotProperties;
import io.github.michael1297.twinbybot.profile.ProfileCard;

/**
 * twinby.scoring.filters. Verification and distance are read from the card text before any model call; the other
 * filters run on the fields the model read off the card. Each check returns the reason for skipping, if any.
 */
@Component
public class ProfileFilters {

    private static final Pattern DISTANCE_KM = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*км", Pattern.UNICODE_CASE);

    private final BotProperties.Filters f;

    public ProfileFilters(BotProperties properties) {
        this.f = properties.scoring().filters();
    }

    /** Checks that need no model: verification mark and distance on the card. */
    public Optional<String> beforeModel(ProfileCard card) {
        String text = card.rawText() == null ? "" : card.rawText().toLowerCase(Locale.ROOT);
        if (f.verifiedOnly() && !text.contains("верифицир") && !text.contains("verified")) {
            return Optional.of("Фильтр: профиль не верифицирован");
        }
        if (f.maxDistanceKm() > 0) {
            Matcher m = DISTANCE_KM.matcher(text);
            if (m.find()) {
                double km = Double.parseDouble(m.group(1).replace(',', '.'));
                if (km > f.maxDistanceKm()) {
                    return Optional.of("Фильтр: " + m.group(1) + " км, больше " + f.maxDistanceKm());
                }
            } else if (skipUnknown()) {
                return Optional.of("Фильтр: расстояние не указано");
            }
        }
        return Optional.empty();
    }

    /** Checks on the profile fields the model extracted. */
    public Optional<String> afterModel(ProfileScorer.Facts facts) {
        ProfileScorer.Facts x = facts == null ? ProfileScorer.Facts.UNKNOWN : facts;

        if (is(f.children(), "without")) {
            if (eq(x.children(), "yes")) {
                return reason("есть дети");
            }
            if (unknown(x.children()) && skipUnknown()) {
                return reason("про детей не указано");
            }
        } else if (is(f.children(), "with")) {
            if (eq(x.children(), "no")) {
                return reason("нет детей");
            }
            if (unknown(x.children()) && skipUnknown()) {
                return reason("про детей не указано");
            }
        }

        if (is(f.smoking(), "non-smoker")) {
            if (eq(x.smoking(), "yes") || eq(x.smoking(), "sometimes")) {
                return reason("курит");
            }
            if (unknown(x.smoking()) && skipUnknown()) {
                return reason("про курение не указано");
            }
        }

        if (is(f.alcohol(), "non-drinker") || is(f.alcohol(), "not-often")) {
            boolean drinks = is(f.alcohol(), "non-drinker")
                    ? eq(x.alcohol(), "often") || eq(x.alcohol(), "sometimes")
                    : eq(x.alcohol(), "often");
            if (drinks) {
                return reason("алкоголь: " + x.alcohol());
            }
            if (unknown(x.alcohol()) && skipUnknown()) {
                return reason("про алкоголь не указано");
            }
        }

        if (f.minHeight() > 0 || f.maxHeight() > 0) {
            Integer h = x.heightCm();
            if (h == null || h <= 0) {
                if (skipUnknown()) {
                    return reason("рост не указан");
                }
            } else if (f.minHeight() > 0 && h < f.minHeight()) {
                return reason("рост " + h + " меньше " + f.minHeight());
            } else if (f.maxHeight() > 0 && h > f.maxHeight()) {
                return reason("рост " + h + " больше " + f.maxHeight());
            }
        }

        if (is(f.lookingFor(), "serious")) {
            if (eq(x.lookingFor(), "casual") || eq(x.lookingFor(), "friendship")) {
                return reason("ищет: " + x.lookingFor());
            }
            if (unknown(x.lookingFor()) && skipUnknown()) {
                return reason("цель знакомства не указана");
            }
        }

        if (is(f.education(), "higher")) {
            if (eq(x.education(), "other")) {
                return reason("нет высшего образования");
            }
            if (unknown(x.education()) && skipUnknown()) {
                return reason("образование не указано");
            }
        }

        if (x.zodiac() != null && !x.zodiac().isBlank()) {
            for (String sign : f.zodiacExclude()) {
                if (sign.equalsIgnoreCase(x.zodiac().strip())) {
                    return reason("знак зодиака " + x.zodiac());
                }
            }
        }
        return Optional.empty();
    }

    private boolean skipUnknown() {
        return is(f.unknown(), "skip");
    }

    private static Optional<String> reason(String what) {
        return Optional.of("Фильтр: " + what);
    }

    private static boolean is(String setting, String value) {
        return setting != null && setting.strip().equalsIgnoreCase(value);
    }

    private static boolean eq(String fact, String value) {
        return fact != null && fact.strip().equalsIgnoreCase(value);
    }

    private static boolean unknown(String fact) {
        return fact == null || fact.isBlank() || eq(fact, "unknown");
    }
}
