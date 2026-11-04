package io.github.michael1297.twinbybot.chat;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface DraftRepository extends JpaRepository<Draft, Long> {

    Optional<Draft> findFirstByConversationAndReplyToOrderByIdDesc(Conversation conversation, ChatMessage replyTo);

    Optional<Draft> findFirstByConversationAndReplyToIsNullOrderByIdDesc(Conversation conversation);

    @Query("select d from Draft d join fetch d.conversation order by d.id desc")
    List<Draft> findRecent(Pageable pageable);
}
