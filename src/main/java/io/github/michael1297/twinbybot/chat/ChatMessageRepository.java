package io.github.michael1297.twinbybot.chat;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    Optional<ChatMessage> findByConversationAndDirectionAndText(Conversation conversation,
            ChatMessage.Direction direction, String text);

    /** Newest first; callers reverse for chronological order. */
    @Query("select m from ChatMessage m where m.conversation = :conversation order by m.id desc")
    List<ChatMessage> findLatest(Conversation conversation, Pageable pageable);
}
