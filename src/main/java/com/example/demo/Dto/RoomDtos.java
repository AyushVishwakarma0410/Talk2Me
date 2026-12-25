package com.example.demo.Dto;

import java.time.LocalDateTime;

public final class RoomDtos {

    private RoomDtos() {
    }

    public record CreateRoomRequest(
            String code,
            String name,
            String creatorUsername,
            boolean isPrivate
    ) {
    }

    public record JoinRoomRequest(String username, String role) {
    }

    public record EnterRoomRequest(String username, String code) {
    }

    public record EnterPrivateRoomRequest(
            String username,
            String code,
            String hostUsername,
            String joinCode
    ) {
    }

    public record RotateCodeRequest(String username) {
    }

    public record MarkReadRequest(String username, Long messageId) {
    }

    public record RoomResponse(
            Long id,
            String roomKey,
            String code,
            String name,
            boolean isPrivate,
            boolean requiresCode,
            String hostUsername,
            String joinCode,
            LocalDateTime createdAt
    ) {
    }

    public record SearchRoomResponse(
            Long id,
            String roomKey,
            String code,
            String name,
            boolean isPrivate,
            boolean requiresCode,
            String hostUsername,
            boolean isMember,
            boolean isHost
    ) {
    }

    public record EnterRoomResponse(
            String roomKey,
            String roomCode,
            String username,
            String role,
            boolean firstTimeJoin,
            Long lastReadMessageId
    ) {
    }

    public record RotateCodeResponse(
            String roomKey,
            String roomCode,
            String hostUsername,
            String joinCode
    ) {
    }

    public record MemberResponse(
            Long userId,
            String username,
            String role,
            Long lastReadMessageId,
            LocalDateTime lastReadAt
    ) {
    }

    public record UnreadResponse(String roomKey, String username, long unreadCount) {
    }
}