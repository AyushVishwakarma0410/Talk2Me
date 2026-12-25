package com.example.demo.Repository;

import com.example.demo.Model.ChatMessage;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChatRepository extends JpaRepository<ChatMessage, Long> {

    List<ChatMessage> findByRoomIdOrderByTimestampAsc(String roomId);

    List<ChatMessage> findTop50ByRoomIdOrderByIdDesc(String roomId);

    Optional<ChatMessage> findTopByRoomIdOrderByIdDesc(String roomId);

    long countByRoomIdAndIdGreaterThan(String roomId, Long lastReadMessageId);

    long countByRoomId(String roomId);

    long deleteByRoomId(String normalizedRoom);
    Optional<ChatMessage> findFirstByRoomIdAndSenderIgnoreCaseAndTypeOrderByIdAsc(
            String roomId,
            String sender,
            ChatMessage.MessageType type
    );
}