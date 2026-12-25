package com.example.demo.Dto;

import java.time.LocalDateTime;

public final class ChatDtos {

    private ChatDtos() {
    }

    public record ChatMessageDto(
            Long id,
            String roomId,
            Long roomRefId,
            String sender,
            Long senderUserId,
            String content,
            String type,
            LocalDateTime timestamp,
            String formattedTime
    ) {
    }
}