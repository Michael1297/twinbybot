package io.github.michael1297.twinbybot.profile;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface DecisionRepository extends JpaRepository<Decision, Long> {

    Optional<Decision> findFirstByProfileOrderByCreatedAtDesc(Profile profile);

    long countByVerdictAndExecutedTrueAndCreatedAtAfter(Verdict verdict, Instant after);

    List<Decision> findByProfileIdOrderByCreatedAtDesc(Long profileId);

    @Query("select d from Decision d join fetch d.profile order by d.createdAt desc")
    List<Decision> findRecent(Pageable pageable);
}
