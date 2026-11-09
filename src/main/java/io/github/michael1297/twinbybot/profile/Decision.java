package io.github.michael1297.twinbybot.profile;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;

@Entity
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
    @JoinColumn(name = "profile_id")
    private Profile profile;

    @Enumerated(EnumType.STRING)
    private Verdict verdict;

    private int score;

    /** Newline-separated. */
    private String reasons;

    /** Newline-separated. */
    private String redFlags;

    @Enumerated(EnumType.STRING)
    private Source source;

    /** True once the swipe was actually performed by the bot (auto-like mode). */
    private boolean executed;

    private Instant createdAt;

    protected Decision() {
    }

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

    public Long getId() {
        return id;
    }

    public Profile getProfile() {
        return profile;
    }

    public Verdict getVerdict() {
        return verdict;
    }

    public int getScore() {
        return score;
    }

    public String getReasons() {
        return reasons;
    }

    public String getRedFlags() {
        return redFlags;
    }

    public Source getSource() {
        return source;
    }

    public boolean isExecuted() {
        return executed;
    }

    public void markExecuted() {
        this.executed = true;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
