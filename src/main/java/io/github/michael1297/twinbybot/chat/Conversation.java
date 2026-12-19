package io.github.michael1297.twinbybot.chat;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import io.github.michael1297.twinbybot.profile.Profile;

/** A chat with one match. Keyed by the name in the chat header, the only identity the UI exposes. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Conversation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String peerName;

    // Eager: the drafting code reads the bio outside a persistence session.
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "profile_id", columnDefinition = "integer references profile(id)")
    private Profile profile;

    private Instant matchedAt;
    @Column(nullable = false)
    private Instant lastSeenAt;

    public Conversation(String peerName, Instant now) {
        this.peerName = peerName;
        this.lastSeenAt = now;
    }

    public void linkProfile(Profile profile) {
        this.profile = profile;
    }

    public void markMatched(Instant at) {
        if (matchedAt == null) {
            matchedAt = at;
        }
    }

    public void touch(Instant at) {
        this.lastSeenAt = at;
    }
}
