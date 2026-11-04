package io.github.michael1297.twinbybot.review;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import io.github.michael1297.twinbybot.policy.PolicyEngine;

/**
 * Numbers for the stats page. Timestamps are stored as epoch milliseconds, so days are cut in Java in the
 * server's time zone rather than with SQLite's 'localtime'.
 */
@Service
public class StatsService {

    public record Totals(long profiles, long likes, long skips, long ruleSkips, long autoSwipes, long matches,
            long conversations, long messagesIn, long messagesOut, long drafts, long handoffs, Double avgScore) {
    }

    /** One calendar day; {@code date} is ISO (2026-11-04). */
    public record Day(String date, long likes, long skips, long autoSwipes, long matches, long drafts) {
    }

    /** @param scoreHistogram model scores in ten buckets: 0-9, 10-19, ... 90-100 */
    public record Stats(Instant generatedAt, String zone, Totals totals, List<Day> days, long[] scoreHistogram,
            long autoLikesToday, int maxAutoLikesPerDay) {
    }

    private final JdbcClient jdbc;
    private final PolicyEngine policy;
    private final Clock clock;

    public StatsService(JdbcClient jdbc, PolicyEngine policy, Clock clock) {
        this.jdbc = jdbc;
        this.policy = policy;
        this.clock = clock;
    }

    public Stats stats(int dayCount) {
        ZoneId zone = clock.getZone();
        LocalDate today = LocalDate.now(clock);
        LocalDate first = today.minusDays(dayCount - 1L);
        long since = first.atStartOfDay(zone).toInstant().toEpochMilli();

        Map<LocalDate, long[]> perDay = new LinkedHashMap<>();
        for (LocalDate d = first; !d.isAfter(today); d = d.plusDays(1)) {
            perDay.put(d, new long[5]);
        }
        jdbc.sql("select created_at, verdict, executed from decision where created_at >= ?")
                .param(since)
                .query((rs, n) -> {
                    long[] day = perDay.get(dayOf(rs.getLong(1), zone));
                    if (day != null) {
                        day["LIKE".equals(rs.getString(2)) ? 0 : 1]++;
                        if (rs.getBoolean(3)) {
                            day[2]++;
                        }
                    }
                    return null;
                })
                .list();
        countPerDay("select matched_at from conversation where matched_at >= ?", since, zone, perDay, 3);
        countPerDay("select created_at from draft where created_at >= ?", since, zone, perDay, 4);

        List<Day> days = new ArrayList<>();
        perDay.forEach((date, v) -> days.add(new Day(date.toString(), v[0], v[1], v[2], v[3], v[4])));

        long[] histogram = new long[10];
        jdbc.sql("select score from decision where source = 'MODEL'")
                .query(Integer.class)
                .list()
                .forEach(score -> histogram[Math.min(9, Math.max(0, score) / 10)]++);

        return new Stats(clock.instant(), zone.getId(), totals(), days, histogram, policy.autoLikesToday(),
                policy.maxAutoLikesPerDay());
    }

    private Totals totals() {
        return new Totals(
                count("select count(*) from profile"),
                count("select count(*) from decision where verdict = 'LIKE'"),
                count("select count(*) from decision where verdict = 'SKIP'"),
                count("select count(*) from decision where source = 'RULES'"),
                count("select count(*) from decision where executed = 1"),
                count("select count(*) from conversation where matched_at is not null"),
                count("select count(*) from conversation"),
                count("select count(*) from chat_message where direction = 'IN'"),
                count("select count(*) from chat_message where direction = 'OUT'"),
                count("select count(*) from draft"),
                count("select count(*) from draft where handoff = 1"),
                jdbc.sql("select avg(score) from decision where source = 'MODEL'").query(Double.class).optional()
                        .orElse(null));
    }

    private long count(String sql) {
        return jdbc.sql(sql).query(Long.class).single();
    }

    private void countPerDay(String sql, long since, ZoneId zone, Map<LocalDate, long[]> perDay, int slot) {
        jdbc.sql(sql).param(since).query(Long.class).list().forEach(millis -> {
            long[] day = perDay.get(dayOf(millis, zone));
            if (day != null) {
                day[slot]++;
            }
        });
    }

    private static LocalDate dayOf(long epochMillis, ZoneId zone) {
        return Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate();
    }
}
