package io.github.michael1297.twinbybot.review;

import java.text.NumberFormat;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

/**
 * Russian formatting for the templates, as {@code ${@fmt.when(d.createdAt)}}. Times are in the server's time zone,
 * the same one the stats cut days in.
 */
@Component("fmt")
public class WebFormat {

    private static final Locale RU = Locale.forLanguageTag("ru");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM, HH:mm", RU);
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("d MMMM, HH:mm", RU);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss", RU);
    private static final DateTimeFormatter LONG_DATE = DateTimeFormatter.ofPattern("EE, d MMMM", RU);

    private final ZoneId zone;

    public WebFormat(Clock clock) {
        this.zone = clock.getZone();
    }

    /** 4 нояб., 18:26 */
    public String when(Instant t) {
        return t == null ? "" : WHEN.format(t.atZone(zone));
    }

    /** 4 ноября, 18:26 */
    public String dateTime(Instant t) {
        return t == null ? "" : DATE_TIME.format(t.atZone(zone));
    }

    /** 18:26:05 */
    public String time(Instant t) {
        return t == null ? "" : TIME.format(t.atZone(zone));
    }

    /** вт, 4 ноября, from an ISO date */
    public String longDate(String isoDate) {
        return LONG_DATE.format(LocalDate.parse(isoDate));
    }

    /** 1 234 with Russian grouping */
    public String number(long n) {
        return NumberFormat.getIntegerInstance(RU).format(n);
    }

    /** 42% of b, or a dash when b is 0 */
    public String pct(long a, long b) {
        return b > 0 ? Math.round(a * 100.0 / b) + "%" : "—";
    }

    /** 64%, or a dash when there is no score yet */
    public String score(Double score) {
        return score == null ? "—" : Math.round(score) + "%";
    }

    /** a as a share of b for a meter's width, 0-100 */
    public long share(long a, long b) {
        return Math.min(100, Math.round(a * 100.0 / Math.max(1, b)));
    }

    /** Диана, 26 */
    public String person(String name, Integer age) {
        return StringUtils.defaultIfBlank(name, "Без имени") + (age == null ? "" : ", " + age);
    }

    /** Newline-separated reasons on one line */
    public String lines(String text) {
        return StringUtils.replace(StringUtils.strip(text), "\n", "; ");
    }
}
