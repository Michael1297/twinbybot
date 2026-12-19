package io.github.michael1297.twinbybot.profile;

import java.time.Instant;

import org.hibernate.annotations.ColumnDefault;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Profile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String fingerprint;
    private String name;
    private Integer age;
    private String bio;
    private String rawText;
    @Column(nullable = false)
    private Instant firstSeen;
    @Column(nullable = false)
    @ColumnDefault("1")
    private int seenCount = 1;

    void seenAgain() {
        seenCount++;
    }

    public Profile(ProfileCard card, Instant firstSeen) {
        this.fingerprint = card.fingerprint();
        this.name = card.name();
        this.age = card.age();
        this.bio = card.bio();
        this.rawText = card.rawText();
        this.firstSeen = firstSeen;
    }
}
