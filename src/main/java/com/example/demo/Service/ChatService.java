package com.example.demo.Service;

import com.example.demo.Model.ChatMessage;
import com.example.demo.Repository.ChatRepository;
import org.springframework.stereotype.Service;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class ChatService {

    private final ChatRepository chatRepository;

    public ChatService(ChatRepository chatRepository) {
        this.chatRepository = chatRepository;
    }

    private String normalizeRoom(String roomId) {
        return (roomId == null || roomId.isBlank()) ? "general" : roomId.trim().toLowerCase();
    }

    public List<ChatMessage> getHistoryForRoom(String roomId) {
        return chatRepository.findByRoomIdOrderByTimestampAsc(normalizeRoom(roomId));
    }

    public void processMessage(ChatMessage message) {
        message.setRoomId(normalizeRoom(message.getRoomId()));
        if (message.getTimestamp() == null) {
            message.setTimestamp(LocalDateTime.now());
        }
        chatRepository.save(message);
    }

    public long clearHistoryForRoom(String roomId) {
        String normalizedRoom = normalizeRoom(roomId);
        return chatRepository.deleteByRoomId(normalizedRoom);
    }

    public boolean deleteMessageById(Long id) {
        if (!chatRepository.existsById(id)) {
            return false;
        }
        chatRepository.deleteById(id);
        return true;
    }
}