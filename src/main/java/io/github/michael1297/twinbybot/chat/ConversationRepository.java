package io.github.michael1297.twinbybot.chat;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ConversationRepository extends JpaRepository<Conversation, Long> {

    Optional<Conversation> findByPeerName(String peerName);

    Optional<Conversation> findFirstByProfileIdOrderByLastSeenAtDesc(Long profileId);
}
