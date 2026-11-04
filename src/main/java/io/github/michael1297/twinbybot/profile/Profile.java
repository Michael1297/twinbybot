package io.github.michael1297.twinbybot.profile;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
public class Profile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String fingerprint;
    private String name;
    private Integer age;
    private String bio;
    private String rawText;
    private Instant firstSeen;

    protected Profile() {
    }

    public Profile(ProfileCard card, Instant firstSeen) {
        this.fingerprint = card.fingerprint();
        this.name = card.name();
        this.age = card.age();
        this.bio = card.bio();
        this.rawText = card.rawText();
        this.firstSeen = firstSeen;
    }

    public Long getId() {
        return id;
    }

    public String getFingerprint() {
        return fingerprint;
    }

    public String getName() {
        return name;
    }

    public Integer getAge() {
        return age;
    }

    public String getBio() {
        return bio;
    }

    public String getRawText() {
        return rawText;
    }

    public Instant getFirstSeen() {
        return firstSeen;
    }
}
