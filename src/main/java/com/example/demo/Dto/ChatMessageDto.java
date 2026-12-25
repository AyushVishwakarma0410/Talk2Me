package com.example.demo.Dto;

import java.time.LocalDateTime;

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