package io.github.michael1297.twinbybot.review;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedCaseInsensitiveMap;
import org.springframework.web.util.HtmlUtils;

import lombok.RequiredArgsConstructor;

/**
 * Search over stored profiles for the /profiles page: full text through the FTS5 table profile_fts
 * (search-schema.sql) and filters on the profile and its latest decision. Timestamps are epoch milliseconds; days are
 * cut in the server's time zone, as on the stats page.
 */
@Service
@RequiredArgsConstructor
public class ProfileSearchService {

    public static final int PAGE_SIZE = 50;

    /**
     * The page's query parameters; all optional.
     *
     * @param in     where the words are looked for: all, profile (name and bio), card (the whole card text), ai
     *               (reasons and red flags)
     * @param sort   new (first seen, newest first), relevance (needs words), score (latest score, highest first)
     * @param page   1-based
     */
    public record ProfileSearch(String q, String in, String verdict, String auto, String source,
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Integer ageMin, Integer ageMax, Integer scoreMin, Integer scoreMax, String sort, Integer page) {

        public int pageOrFirst() {
            return page == null || page < 1 ? 1 : page;
        }

        public boolean hasWords() {
            return !words(q).isEmpty();
        }
    }

    /** One profile with its latest decision (null fields when it was never decided); snippet is safe HTML. */
    public record Hit(long profileId, String name, Integer age, Instant firstSeen, String verdict, Integer score,
            String source, boolean executed, String reasons, String redFlags, String snippet) {
    }

    public record Result(List<Hit> hits, long total, int page, int pages) {
    }

    /** FTS5 column filters for "where to look"; looked up with the page's parameter as typed. */
    private static final Map<String, String> COLUMNS = new LinkedCaseInsensitiveMap<>() {{
        put("profile", "{name bio}");
        put("card", "{raw_text}");
        put("ai", "{ai}");
    }};

    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    /** Start and end of a match in snippet(): control characters no profile text contains, replaced after escaping. */
    private static final String MARK_START = "\u0002";
    private static final String MARK_END = "\u0003";

    private final JdbcClient jdbc;
    private final Clock clock;

    public Result search(ProfileSearch s) {
        List<Object> params = new ArrayList<>();
        StringBuilder from = new StringBuilder(" FROM profile p"
                + " LEFT JOIN decision d ON d.id = (SELECT max(id) FROM decision WHERE profile_id = p.id)");
        String match = matchExpression(s);
        if (match != null) {
            from.append(" JOIN profile_fts ON profile_fts.rowid = p.id AND profile_fts MATCH ?");
            params.add(match);
        }
        List<String> where = new ArrayList<>();
        if (StringUtils.isNotBlank(s.verdict())) {
            where.add("d.verdict = ?");
            params.add(s.verdict().strip().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.isNotBlank(s.source())) {
            where.add("d.source = ?");
            params.add(s.source().strip().toUpperCase(Locale.ROOT));
        }
        if ("yes".equalsIgnoreCase(s.auto()) || "no".equalsIgnoreCase(s.auto())) {
            where.add("d.executed = ?");
            params.add("yes".equalsIgnoreCase(s.auto()));
        }
        ZoneId zone = clock.getZone();
        if (s.from() != null) {
            where.add("p.first_seen >= ?");
            params.add(s.from().atStartOfDay(zone).toInstant().toEpochMilli());
        }
        if (s.to() != null) {
            where.add("p.first_seen < ?");
            params.add(s.to().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli());
        }
        range(where, params, "p.age", s.ageMin(), s.ageMax());
        range(where, params, "d.score", s.scoreMin(), s.scoreMax());
        if (!where.isEmpty()) {
            from.append(" WHERE ").append(String.join(" AND ", where));
        }

        long total = jdbc.sql("SELECT count(*)" + from).params(params).query(Long.class).single();
        int pages = (int) Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.min(s.pageOrFirst(), pages);

        String snippet = match == null ? "NULL"
                : "snippet(profile_fts, -1, '" + MARK_START + "', '" + MARK_END + "', '…', 12)";
        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(PAGE_SIZE);
        pageParams.add((long) (page - 1) * PAGE_SIZE);
        List<Hit> hits = jdbc.sql("SELECT p.id, p.name, p.age, p.first_seen, d.verdict, d.score, d.source, d.executed,"
                        + " d.reasons, d.red_flags, " + snippet + from + " ORDER BY " + order(s, match != null)
                        + " LIMIT ? OFFSET ?")
                .params(pageParams)
                .query((rs, n) -> new Hit(rs.getLong(1), rs.getString(2), (Integer) rs.getObject(3),
                        Instant.ofEpochMilli(rs.getLong(4)), rs.getString(5), (Integer) rs.getObject(6),
                        rs.getString(7), rs.getBoolean(8), rs.getString(9), rs.getString(10),
                        highlighted(rs.getString(11))))
                .list();
        return new Result(hits, total, page, pages);
    }

    /**
     * The words of the query as an FTS5 expression, or null without words: each word quoted (so nothing the person
     * types is FTS syntax) and matched as a prefix, all of them required, within the chosen columns.
     */
    static String matchExpression(ProfileSearch s) {
        List<String> words = words(s.q());
        if (words.isEmpty()) {
            return null;
        }
        String all = words.stream().map(w -> "\"" + w + "\"*").collect(Collectors.joining(" AND "));
        String columns = s.in() == null ? null : COLUMNS.get(s.in().strip());
        return columns == null ? all : columns + " : (" + all + ")";
    }

    /** Letters and digits only, with ё folded to е as in the index. */
    static List<String> words(String q) {
        List<String> words = new ArrayList<>();
        if (q == null) {
            return words;
        }
        Matcher m = WORD.matcher(q.replace('ё', 'е').replace('Ё', 'Е'));
        while (m.find()) {
            words.add(m.group());
        }
        return words;
    }

    private static void range(List<String> where, List<Object> params, String column, Integer min, Integer max) {
        if (min != null) {
            where.add(column + " >= ?");
            params.add(min);
        }
        if (max != null) {
            where.add(column + " <= ?");
            params.add(max);
        }
    }

    private static String order(ProfileSearch s, boolean byText) {
        if ("relevance".equalsIgnoreCase(s.sort()) && byText) {
            return "bm25(profile_fts), p.id DESC";
        }
        if ("score".equalsIgnoreCase(s.sort())) {
            return "d.score IS NULL, d.score DESC, p.id DESC";
        }
        return "p.first_seen DESC, p.id DESC";
    }

    /** The FTS snippet as HTML: the profile's text escaped, the matches in mark tags. */
    private static String highlighted(String snippet) {
        if (snippet == null || snippet.isBlank()) {
            return null;
        }
        return HtmlUtils.htmlEscape(snippet.replace('\n', ' '))
                .replace(MARK_START, "<mark>")
                .replace(MARK_END, "</mark>");
    }
}
