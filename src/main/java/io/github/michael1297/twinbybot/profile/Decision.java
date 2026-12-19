package io.github.michael1297.twinbybot.profile;

import java.time.Instant;

import org.hibernate.annotations.ColumnDefault;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(indexes = {
        @Index(name = "idx_decision_profile", columnList = "profile_id"),
        @Index(name = "idx_decision_created", columnList = "created_at")
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Decision {

    /** Who made the call: hard rules before the model, or the model itself. */
    public enum Source {
        RULES,
        MODEL,
        /** The model refused to score the profile (its content filter); skipped without a score. */
        REFUSED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "profile_id", columnDefinition = "integer references profile(id)")
    private Profile profile;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Verdict verdict;

    @Column(nullable = false)
    private int score;

    /** Newline-separated. */
    private String reasons;

    /** Newline-separated. */
    private String redFlags;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Source source;

    /** True once the swipe was actually performed by the bot (auto-like mode). */
    @Column(nullable = false)
    @ColumnDefault("0")
    private boolean executed;

    @Column(nullable = false)
    private Instant createdAt;

    public Decision(Profile profile, Verdict verdict, int score, String reasons, String redFlags, Source source,
            Instant createdAt) {
        this.profile = profile;
        this.verdict = verdict;
        this.score = score;
        this.reasons = reasons;
        this.redFlags = redFlags;
        this.source = source;
        this.createdAt = createdAt;
    }

    public void markExecuted() {
        this.executed = true;
    }
}
