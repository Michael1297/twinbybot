package io.github.michael1297.twinbybot.chat;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"conversation_id", "direction", "text"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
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
    @JoinColumn(name = "conversation_id", columnDefinition = "integer references conversation(id)")
    private Conversation conversation;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Direction direction;

    @Column(nullable = false)
    private String text;

    /** When the bot first saw it on screen; message timestamps are not reliably exposed by the UI. */
    @Column(nullable = false)
    private Instant seenAt;

    public ChatMessage(Conversation conversation, Direction direction, String text, Instant seenAt) {
        this.conversation = conversation;
        this.direction = direction;
        this.text = text;
        this.seenAt = seenAt;
    }
}
