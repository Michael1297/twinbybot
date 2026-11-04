package io.github.michael1297.twinbybot.profile;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ProfileRepository extends JpaRepository<Profile, Long> {

    Optional<Profile> findByFingerprint(String fingerprint);

    Optional<Profile> findFirstByNameOrderByFirstSeenDesc(String name);
}
