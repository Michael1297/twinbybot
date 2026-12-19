package io.github.michael1297.twinbybot.review;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.apache.commons.lang3.EnumUtils;
import org.apache.commons.lang3.StringUtils;
import org.hibernate.SessionFactory;
import org.hibernate.query.criteria.HibernateCriteriaBuilder;
import org.hibernate.query.criteria.JpaCriteriaQuery;
import org.hibernate.query.criteria.JpaEntityJoin;
import org.hibernate.query.criteria.JpaRoot;
import org.hibernate.query.criteria.JpaSubQuery;
import org.hibernate.query.sqm.tree.SqmJoinType;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedCaseInsensitiveMap;
import org.springframework.web.util.HtmlUtils;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;

import lombok.RequiredArgsConstructor;

import io.github.michael1297.twinbybot.profile.Decision;
import io.github.michael1297.twinbybot.profile.Profile;
import io.github.michael1297.twinbybot.profile.Verdict;

/**
 * Search over stored profiles for the /profiles page, built with the Criteria API: full text through the FTS5 table
 * profile_fts (search-schema.sql, mapped read-only as {@link ProfileFts}) and filters on the profile and its latest
 * decision. Days are cut in the server's time zone, as on the stats page.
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
            Integer ageMin, Integer ageMax, Integer scoreMin, Integer scoreMax, Integer seenMin, String sort, Integer page) {

        public int pageOrFirst() {
            return page == null || page < 1 ? 1 : page;
        }

        public boolean hasWords() {
            return !words(q).isEmpty();
        }
    }

    /** One profile with its latest decision (null fields when it was never decided); snippet is safe HTML. */
    public record Hit(long profileId, String name, Integer age, Instant firstSeen, String verdict, Integer score,
            String source, boolean executed, String reasons, String redFlags, String snippet, int seenCount) {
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

    private final EntityManager em;
    private final Clock clock;

    /** The joins and conditions of one search; built the same way for the count and for the page. */
    private record Joins(JpaRoot<Profile> profile, JpaEntityJoin<Decision> decision, JpaEntityJoin<ProfileFts> fts,
            List<Predicate> where) {
    }

    @Transactional(readOnly = true)
    public Result search(ProfileSearch s) {
        HibernateCriteriaBuilder cb = em.getEntityManagerFactory().unwrap(SessionFactory.class).getCriteriaBuilder();
        String match = matchExpression(s);

        JpaCriteriaQuery<Long> count = cb.createQuery(Long.class);
        Joins c = joins(cb, count, s, match);
        count.select(cb.count(c.profile())).where(c.where().toArray(Predicate[]::new));
        long total = em.createQuery(count).getSingleResult();
        int pages = (int) Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.min(s.pageOrFirst(), pages);

        JpaCriteriaQuery<Tuple> rows = cb.createTupleQuery();
        Joins r = joins(cb, rows, s, match);
        JpaRoot<Profile> p = r.profile();
        JpaEntityJoin<Decision> d = r.decision();
        Expression<String> snippet = r.fts() == null ? cb.nullLiteral(String.class)
                : cb.function("snippet", String.class, r.fts().get("table"), cb.literal(-1), cb.literal(MARK_START),
                        cb.literal(MARK_END), cb.literal("…"), cb.literal(12));
        rows.multiselect(p.get("id"), p.get("name"), p.get("age"), p.get("firstSeen"), d.get("verdict"),
                        d.get("score"), d.get("source"), d.get("executed"), d.get("reasons"), d.get("redFlags"),
                        snippet, p.get("seenCount"))
                .where(r.where().toArray(Predicate[]::new))
                .orderBy(order(cb, s, r));
        List<Hit> hits = em.createQuery(rows)
                .setFirstResult((page - 1) * PAGE_SIZE)
                .setMaxResults(PAGE_SIZE)
                .getResultStream()
                .map(t -> new Hit(t.get(0, Long.class), t.get(1, String.class), t.get(2, Integer.class),
                        t.get(3, Instant.class), Objects.toString(t.get(4), null), t.get(5, Integer.class),
                        Objects.toString(t.get(6), null), Boolean.TRUE.equals(t.get(7)), t.get(8, String.class),
                        t.get(9, String.class), highlighted(t.get(10, String.class)), t.get(11, Integer.class)))
                .toList();
        return new Result(hits, total, page, pages);
    }

    /**
     * The profile, its latest decision (a left join: a profile may have none), the FTS row when there are words, and
     * the page's filters.
     */
    private Joins joins(HibernateCriteriaBuilder cb, JpaCriteriaQuery<?> query, ProfileSearch s, String match) {
        JpaRoot<Profile> p = query.from(Profile.class);
        JpaSubQuery<Long> latest = query.subquery(Long.class);
        JpaRoot<Decision> any = latest.from(Decision.class);
        latest.select(cb.max(any.get("id"))).where(cb.equal(any.get("profile"), p));
        JpaEntityJoin<Decision> d = p.join(Decision.class, SqmJoinType.LEFT);
        d.on(cb.equal(d.get("id"), latest));
        JpaEntityJoin<ProfileFts> fts = null;
        if (match != null) {
            fts = p.join(ProfileFts.class);
            fts.on(cb.equal(fts.get("id"), p.get("id")), cb.equal(fts.get("table"), match));
        }

        List<Predicate> where = new ArrayList<>();
        if (StringUtils.isNotBlank(s.verdict())) {
            where.add(isEnum(cb, d.get("verdict"), Verdict.class, s.verdict()));
        }
        if (StringUtils.isNotBlank(s.source())) {
            where.add(isEnum(cb, d.get("source"), Decision.Source.class, s.source()));
        }
        if ("yes".equalsIgnoreCase(s.auto()) || "no".equalsIgnoreCase(s.auto())) {
            where.add(cb.equal(d.get("executed"), "yes".equalsIgnoreCase(s.auto())));
        }
        ZoneId zone = clock.getZone();
        if (s.from() != null) {
            where.add(cb.greaterThanOrEqualTo(p.get("firstSeen"), s.from().atStartOfDay(zone).toInstant()));
        }
        if (s.to() != null) {
            where.add(cb.lessThan(p.get("firstSeen"), s.to().plusDays(1).atStartOfDay(zone).toInstant()));
        }
        range(cb, where, p.get("age"), s.ageMin(), s.ageMax());
        range(cb, where, d.get("score"), s.scoreMin(), s.scoreMax());
        range(cb, where, p.get("seenCount"), s.seenMin(), null);
        return new Joins(p, d, fts, where);
    }

    /** The enum constant typed on the page, ignoring case; an unknown one matches nothing. */
    private static <E extends Enum<E>> Predicate isEnum(HibernateCriteriaBuilder cb, Path<E> path, Class<E> type,
            String value) {
        E constant = EnumUtils.getEnumIgnoreCase(type, value.strip());
        return constant == null ? cb.disjunction() : cb.equal(path, constant);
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

    private static void range(HibernateCriteriaBuilder cb, List<Predicate> where, Path<Integer> path, Integer min,
            Integer max) {
        if (min != null) {
            where.add(cb.ge(path, min));
        }
        if (max != null) {
            where.add(cb.le(path, max));
        }
    }

    private static List<Order> order(HibernateCriteriaBuilder cb, ProfileSearch s, Joins j) {
        Order newest = cb.desc(j.profile().get("id"));
        if ("relevance".equalsIgnoreCase(s.sort()) && j.fts() != null) {
            return List.of(cb.asc(cb.function("bm25", Double.class, j.fts().get("table"))), newest);
        }
        if ("score".equalsIgnoreCase(s.sort())) {
            // Never-scored profiles last.
            return List.of(cb.desc(j.decision().get("score"), false), newest);
        }
        return List.of(cb.desc(j.profile().get("firstSeen")), newest);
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
