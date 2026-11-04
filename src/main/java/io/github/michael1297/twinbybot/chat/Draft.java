package io.github.michael1297.twinbybot.chat;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;

/** A message suggested by the model. The person decides whether to send it. */
@Entity
public class Draft {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id")
    private Conversation conversation;

    /** The incoming message this draft answers; null for an opener. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reply_to_id")
    private ChatMessage replyTo;

    private String text;

    /** The model thinks the person should take over (date, phone number, "are you a bot?", ...). */
    private boolean handoff;

    private String handoffReason;

    private Instant createdAt;

    protected Draft() {
    }

    public Draft(Conversation conversation, ChatMessage replyTo, String text, boolean handoff, String handoffReason,
            Instant createdAt) {
        this.conversation = conversation;
        this.replyTo = replyTo;
        this.text = text;
        this.handoff = handoff;
        this.handoffReason = handoffReason;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public Conversation getConversation() {
        return conversation;
    }

    public ChatMessage getReplyTo() {
        return replyTo;
    }

    public String getText() {
        return text;
    }

    public boolean isHandoff() {
        return handoff;
    }

    public String getHandoffReason() {
        return handoffReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
