package io.github.michael1297.twinbybot.chat;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;

@Entity
public class ChatMessage {

    public enum Direction {
        /** From the match. */
        IN,
        /** From us. */
        OUT
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id")
    private Conversation conversation;

    @Enumerated(EnumType.STRING)
    private Direction direction;

    private String text;

    /** When the bot first saw it on screen; message timestamps are not reliably exposed by the UI. */
    private Instant seenAt;

    protected ChatMessage() {
    }

    public ChatMessage(Conversation conversation, Direction direction, String text, Instant seenAt) {
        this.conversation = conversation;
        this.direction = direction;
        this.text = text;
        this.seenAt = seenAt;
    }

    public Long getId() {
        return id;
    }

    public Conversation getConversation() {
        return conversation;
    }

    public Direction getDirection() {
        return direction;
    }

    public String getText() {
        return text;
    }

    public Instant getSeenAt() {
        return seenAt;
    }
}
