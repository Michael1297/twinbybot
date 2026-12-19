package io.github.michael1297.twinbybot.chat;

import java.time.Instant;

import org.hibernate.annotations.ColumnDefault;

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

/** A message suggested by the model. The person decides whether to send it. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Draft {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id", columnDefinition = "integer references conversation(id)")
    private Conversation conversation;

    /** The incoming message this draft answers; null for an opener. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reply_to_id", columnDefinition = "integer references chat_message(id)")
    private ChatMessage replyTo;

    @Column(nullable = false)
    private String text;

    /** The model thinks the person should take over (date, phone number, "are you a bot?", ...). */
    @Column(nullable = false)
    @ColumnDefault("0")
    private boolean handoff;

    private String handoffReason;

    @Column(nullable = false)
    private Instant createdAt;

    public Draft(Conversation conversation, ChatMessage replyTo, String text, boolean handoff, String handoffReason,
            Instant createdAt) {
        this.conversation = conversation;
        this.replyTo = replyTo;
        this.text = text;
        this.handoff = handoff;
        this.handoffReason = handoffReason;
        this.createdAt = createdAt;
    }
}
