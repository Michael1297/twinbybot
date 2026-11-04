package io.github.michael1297.twinbybot.chat;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;

import io.github.michael1297.twinbybot.profile.Profile;

/** A chat with one match. Keyed by the name in the chat header, the only identity the UI exposes. */
@Entity
public class Conversation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String peerName;

    // Eager: the drafting code reads the bio outside a persistence session.
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "profile_id")
    private Profile profile;

    private Instant matchedAt;
    private Instant lastSeenAt;

    protected Conversation() {
    }

    public Conversation(String peerName, Instant now) {
        this.peerName = peerName;
        this.lastSeenAt = now;
    }

    public Long getId() {
        return id;
    }

    public String getPeerName() {
        return peerName;
    }

    public Profile getProfile() {
        return profile;
    }

    public void linkProfile(Profile profile) {
        this.profile = profile;
    }

    public Instant getMatchedAt() {
        return matchedAt;
    }

    public void markMatched(Instant at) {
        if (matchedAt == null) {
            matchedAt = at;
        }
    }

    public Instant getLastSeenAt() {
        return lastSeenAt;
    }

    public void touch(Instant at) {
        this.lastSeenAt = at;
    }
}
