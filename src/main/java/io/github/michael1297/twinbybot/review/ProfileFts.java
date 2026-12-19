package io.github.michael1297.twinbybot.review;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.Subselect;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * The FTS5 table profile_fts (search-schema.sql), kept by triggers and only read here, for the Criteria queries of
 * {@link ProfileSearchService}. Only what the search needs is mapped.
 */
@Entity
@Immutable
@Subselect("select rowid, profile_fts from profile_fts")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProfileFts {

    /** The profile's id. */
    @Id
    @Column(name = "rowid")
    private Long id;

    /**
     * FTS5's hidden column named after the table: {@code profile_fts = ?} is {@code profile_fts MATCH ?}, and
     * bm25() and snippet() take it as their first argument.
     */
    @Column(name = "profile_fts", insertable = false, updatable = false)
    private String table;
}
