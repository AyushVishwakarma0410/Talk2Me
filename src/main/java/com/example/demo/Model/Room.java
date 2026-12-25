package com.example.demo.Model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "rooms",
        indexes = {
                @Index(name = "idx_rooms_room_key", columnList = "room_key"),
                @Index(name = "idx_rooms_code", columnList = "code"),
                @Index(name = "idx_rooms_join_code", columnList = "join_code")
        }
)
public class Room {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "room_key", nullable = false, unique = true, length = 80)
    private String roomKey;

    @Column(nullable = false, length = 60)
    private String code;

    @Column(nullable = false, length = 100)
    private String name;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by", foreignKey = @ForeignKey(name = "fk_rooms_created_by"))
    private User createdBy;

    @Column(name = "is_private", nullable = false)
    private boolean isPrivate = false;

    @Column(name = "join_code", unique = true, length = 32)
    private String joinCode;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public Room() {
    }

    public Room(String roomKey, String code, String name, User createdBy, boolean isPrivate) {
        this.roomKey = roomKey;
        this.code = code;
        this.name = name;
        this.createdBy = createdBy;
        this.isPrivate = isPrivate;
    }

    @PrePersist
    protected void onCreate() {
        if (this.roomKey != null) {
            this.roomKey = this.roomKey.trim().toLowerCase();
        }
        if (this.code != null) {
            this.code = this.code.trim().toLowerCase();
        }
        if (this.joinCode != null) {
            this.joinCode = this.joinCode.trim().toUpperCase();
        }
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
    }

    public Long getId() {
        return id;
    }

    public String getRoomKey() {
        return roomKey;
    }

    public void setRoomKey(String roomKey) {
        this.roomKey = roomKey;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public User getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(User createdBy) {
        this.createdBy = createdBy;
    }

    public boolean isPrivate() {
        return isPrivate;
    }

    public void setPrivate(boolean isPrivate) {
        this.isPrivate = isPrivate;
    }

    public String getJoinCode() {
        return joinCode;
    }

    public void setJoinCode(String joinCode) {
        this.joinCode = joinCode;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}