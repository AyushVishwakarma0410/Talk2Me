package com.example.demo.Service;

import com.example.demo.Dto.ChatMessageDto;
import com.example.demo.Model.ChatMessage;
import com.example.demo.Model.Room;
import com.example.demo.Repository.ChatRepository;
import com.example.demo.Repository.UserRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ChatService {

    private final ChatRepository chatRepository;
    private final RoomService roomService;
    private final UserRepository userRepository;

    public ChatService(
            ChatRepository chatRepository,
            RoomService roomService,
            UserRepository userRepository
    ) {
        this.chatRepository = chatRepository;
        this.roomService = roomService;
        this.userRepository = userRepository;
    }

    private String normalizeRoomKey(String roomId) {
        return roomService.normalizeKey(roomId);
    }

    @Transactional(readOnly = true)
    public List<ChatMessage> getHistoryForRoom(String roomId) {
        return chatRepository.findByRoomIdOrderByTimestampAsc(normalizeRoomKey(roomId));
    }

    @Transactional(readOnly = true)
    public List<ChatMessageDto> getHistoryDtoForRoom(String roomId) {
        return getHistoryForRoom(roomId).stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ChatMessage> getRecentMessages(String roomId) {
        return chatRepository.findTop50ByRoomIdOrderByIdDesc(normalizeRoomKey(roomId));
    }

    @Transactional(readOnly = true)
    public Optional<Long> getLatestMessageId(String roomId) {
        return chatRepository.findTopByRoomIdOrderByIdDesc(normalizeRoomKey(roomId))
                .map(ChatMessage::getId);
    }

    @Transactional(readOnly = true)
    public Optional<ChatMessage> findMessageById(Long id) {
        return chatRepository.findById(id);
    }

    public ChatMessage processMessage(ChatMessage message) {
        String normalizedKey = normalizeRoomKey(message.getRoomId());
        Room room = roomService.findByRoomKey(normalizedKey)
                .orElseThrow(() -> new IllegalArgumentException("Room not found: " + normalizedKey));

        message.setRoomId(room.getRoomKey());
        message.setRoom(room);

        if (message.getSender() != null && !message.getSender().isBlank()) {
            String normalizedSender = message.getSender().trim();
            message.setSender(normalizedSender);
            if (message.getSenderUser() == null) {
                userRepository.findByUsername(normalizedSender.toLowerCase())
                        .ifPresent(message::setSenderUser);
            }
        }

        if (message.getTimestamp() == null) {
            message.setTimestamp(LocalDateTime.now());
        }

        return chatRepository.save(message);
    }

    public ChatMessageDto processAndMapMessage(ChatMessage message) {
        ChatMessage saved = processMessage(message);
        return toDto(saved);
    }

    public long clearHistoryForRoom(String roomId) {
        String normalizedKey = normalizeRoomKey(roomId);
        return chatRepository.deleteByRoomId(normalizedKey);
    }

    public boolean deleteMessageById(Long id) {
        if (!chatRepository.existsById(id)) {
            return false;
        }
        chatRepository.deleteById(id);
        return true;
    }

    public ChatMessageDto toDto(ChatMessage m) {
        Long roomRefId = m.getRoom() != null ? m.getRoom().getId() : null;
        Long senderUserId = m.getSenderUser() != null ? m.getSenderUser().getId() : null;
        return new ChatMessageDto(
                m.getId(),
                m.getRoomId(),
                roomRefId,
                m.getSender(),
                senderUserId,
                m.getContent(),
                m.getType() != null ? m.getType().name() : "CHAT",
                m.getTimestamp(),
                m.getFormattedTime()
        );
    }
}