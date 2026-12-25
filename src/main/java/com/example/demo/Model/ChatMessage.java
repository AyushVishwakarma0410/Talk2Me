package com.example.demo.Model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Entity
@Table(
        name = "chat_message",
        indexes = {
                @Index(name = "idx_room_timestamp", columnList = "room_id, timestamp"),
                @Index(name = "idx_chat_room_id", columnList = "room_id, id")
        }
)
public class ChatMessage {

    public enum MessageType {
        CHAT,
        JOIN,
        LEAVE
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "room_id", nullable = false)
    private String roomId = "general";

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
            name = "room_ref_id",
            foreignKey = @ForeignKey(name = "fk_chat_message_room")
    )
    @JsonIgnore
    private Room room;

    @Column(nullable = false)
    private String sender;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
            name = "sender_user_id",
            foreignKey = @ForeignKey(name = "fk_chat_message_sender_user")
    )
    @JsonIgnore
    private User senderUser;

    @Column(columnDefinition = "TEXT")
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MessageType type;

    @Column(nullable = false)
    private LocalDateTime timestamp;

    public ChatMessage() {
        this.timestamp = LocalDateTime.now();
    }

    public ChatMessage(String sender, String content, MessageType type) {
        this();
        this.sender = sender;
        this.content = content;
        this.type = type;
    }

    public String getFormattedTime() {
        return timestamp == null ? "" : timestamp.format(DateTimeFormatter.ofPattern("HH:mm"));
    }

    public Long getId() { return id; }

    public String getRoomId() { return roomId; }
    public void setRoomId(String roomId) {
        this.roomId = (roomId == null || roomId.isBlank())
                ? "general"
                : roomId.trim().toLowerCase();
    }

    public Room getRoom() { return room; }
    public void setRoom(Room room) {
        this.room = room;
        if (room != null) {
            String key = (room.getRoomKey() != null && !room.getRoomKey().isBlank())
                    ? room.getRoomKey()
                    : room.getCode();
            if (key != null && !key.isBlank()) {
                this.roomId = key.trim().toLowerCase();
            }
        }
    }

    public User getSenderUser() { return senderUser; }
    public void setSenderUser(User senderUser) {
        this.senderUser = senderUser;
        if (senderUser != null && (this.sender == null || this.sender.isBlank())) {
            this.sender = senderUser.getUsername();
        }
    }

    public MessageType getType() { return type; }
    public void setType(MessageType type) { this.type = type; }

    public LocalDateTime getTimestamp() { return timestamp; }
    public void setTimestamp(LocalDateTime timestamp) { this.timestamp = timestamp; }

    public String getSender() { return sender; }
    public void setSender(String sender) { this.sender = sender; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
}