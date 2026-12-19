package io.github.michael1297.twinbybot.profile;

import java.time.Clock;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

import io.github.michael1297.twinbybot.policy.AppStateStore;

/** Count arrivals in the feed, keeping the last readable card per device across server restarts. */
@Service
@RequiredArgsConstructor
public class FeedProfiles {

    private final ProfileRepository profiles;
    private final AppStateStore state;
    private final Clock clock;

    @Transactional
    public Profile observe(ProfileCard card, String deviceId) {
        Optional<Profile> existing = stored(card);
        Profile profile = existing.orElseGet(() -> profiles.save(new Profile(card, clock.instant())));
        String key = "last-feed-profile:" + deviceId;
        String id = profile.getId().toString();
        if (!id.equals(state.get(key).orElse(null))) {
            existing.ifPresent(Profile::seenAgain);
            state.put(key, id);
        }
        return profile;
    }

    /** The stored profile: by its fingerprint, or by the name, age and bio one that profiles stored earlier have. */
    public Optional<Profile> stored(ProfileCard card) {
        Optional<Profile> profile = profiles.findByFingerprint(card.fingerprint());
        return profile.isPresent() || card.legacyFingerprint().equals(card.fingerprint()) ? profile
                : profiles.findByFingerprint(card.legacyFingerprint());
    }
}
