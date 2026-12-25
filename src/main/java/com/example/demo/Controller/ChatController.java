package com.example.demo.Controller;

import com.example.demo.Dto.ChatMessageDto;
import com.example.demo.Model.ChatMessage;
import com.example.demo.Model.Room;
import com.example.demo.Model.User;
import com.example.demo.Repository.UserRepository;
import com.example.demo.Service.ChatService;
import com.example.demo.Service.RoomService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ChatController {

    private final ChatService chatService;
    private final RoomService roomService;
    private final UserRepository userRepository;
    private final SimpMessagingTemplate messagingTemplate;

    public ChatController(
            ChatService chatService,
            RoomService roomService,
            UserRepository userRepository,
            SimpMessagingTemplate messagingTemplate
    ) {
        this.chatService = chatService;
        this.roomService = roomService;
        this.userRepository = userRepository;
        this.messagingTemplate = messagingTemplate;
    }

    @GetMapping("/history")
    public ResponseEntity<?> getHistory(
            @RequestParam(defaultValue = "general") String roomId,
            @RequestParam(required = false) String username
    ) {
        String normalizedKey = roomService.normalizeKey(roomId);
        Optional<Room> roomOpt = roomService.findByRoomKey(normalizedKey);
        if (roomOpt.isPresent() && roomOpt.get().isPrivate()) {
            User user = findUser(username);
            if (!roomService.isMember(roomOpt.get(), user)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("error", "membership required to view private room history"));
            }
        }
        return ResponseEntity.ok(chatService.getHistoryDtoForRoom(normalizedKey));
    }

    @MessageMapping("/chat/{roomId}/send")
    public void sendMessage(@DestinationVariable String roomId, @Payload ChatMessage message) {
        if (message == null || message.getContent() == null || message.getContent().isBlank()) {
            return;
        }

        String normalizedKey = roomService.normalizeKey(roomId);
        System.out.println("WS SEND roomId=" + roomId + " norm=" + normalizedKey
                + " sender=" + message.getSender() + " content=" + message.getContent());

        Optional<Room> roomOpt = roomService.findByRoomKey(normalizedKey);
        if (roomOpt.isEmpty()) {
            System.out.println("WS DROP: room not found for key=" + normalizedKey);
            return;
        }
        Room room = roomOpt.get();

        Optional<User> userOpt = findUserOptional(message.getSender());
        if (room.isPrivate()) {
            if (userOpt.isEmpty() || !roomService.isMember(room, userOpt.get())) {
                System.out.println("WS DROP: private room membership failed roomKey=" + room.getRoomKey()
                        + " sender=" + message.getSender() + " userFound=" + userOpt.isPresent());
                return;
            }
        } else if (userOpt.isPresent() && !roomService.canAccessRoom(normalizedKey, userOpt.get())) {
            System.out.println("WS DROP: public room access denied roomKey=" + room.getRoomKey()
                    + " sender=" + message.getSender());
            return;
        }

        userOpt.ifPresent(message::setSenderUser);
        message.setRoomId(room.getRoomKey());
        message.setType(ChatMessage.MessageType.CHAT);

        ChatMessageDto savedDto = chatService.processAndMapMessage(message);
        messagingTemplate.convertAndSend("/topic/room/" + savedDto.roomId(), savedDto);
    }
    @MessageMapping("/chat/{roomId}/addUser")
    public void addUser(@DestinationVariable String roomId,
                        @Payload ChatMessage message,
                        SimpMessageHeaderAccessor headerAccessor) {
        if (message == null || message.getSender() == null || message.getSender().isBlank()) {
            return;
        }

        String normalizedKey = roomService.normalizeKey(roomId);
        String username = message.getSender().trim();

        Map<String, Object> sessionAttrs = headerAccessor.getSessionAttributes();
        if (sessionAttrs != null) {
            sessionAttrs.put("username", username);
            sessionAttrs.put("roomId", normalizedKey);
        }

        Optional<User> userOpt = findUserOptional(username);
        if (userOpt.isEmpty()) {
            return;
        }

        User user = userOpt.get();
        Optional<Room> roomOpt = roomService.findByRoomKey(normalizedKey);
        if (roomOpt.isEmpty()) {
            return;
        }
        Room room = roomOpt.get();
        if (room.isPrivate() && !roomService.isMember(room, user)) {
            return;
        }

        String role = roomService.isHost(room, user) ? "HOST" : "MEMBER";
        RoomService.JoinResult joinResult = roomService.joinRoomWithStatus(
                normalizedKey,
                user,
                role
        );

        if (!joinResult.firstTimeJoin()) {
            return;
        }

        message.setSender(username);
        message.setSenderUser(user);
        message.setRoomId(room.getRoomKey());
        message.setType(ChatMessage.MessageType.JOIN);
        message.setContent(username + " joined #" + room.getName() + "!");

        ChatMessageDto savedDto = chatService.processAndMapMessage(message);
        messagingTemplate.convertAndSend("/topic/room/" + savedDto.roomId(), savedDto);
    }

    @DeleteMapping("/history")
    public ResponseEntity<?> clearHistory(
            @RequestParam(defaultValue = "general") String roomId,
            @RequestParam(required = false) String username
    ) {
        String normalizedKey = roomService.normalizeKey(roomId);
        Optional<Room> roomOpt = roomService.findByRoomKey(normalizedKey);

        if (roomOpt.isPresent()) {
            Room room = roomOpt.get();
            if (room.isPrivate() || room.getCreatedBy() != null) {
                User requester = findUser(username);
                if (!roomService.isHost(room, requester)) {
                    return ResponseEntity.status(HttpStatus.FORBIDDEN)
                            .body(Map.of("error", "only the room host can clear history"));
                }
            }
        }

        long deleted = chatService.clearHistoryForRoom(normalizedKey);

        LocalDateTime now = LocalDateTime.now();
        String actor = (username != null && !username.isBlank()) ? username.trim() : "system";
        Long roomRefId = roomOpt.map(Room::getId).orElse(null);
        Long actorUserId = findUserOptional(username).map(User::getId).orElse(null);

        ChatMessageDto clearEvent = new ChatMessageDto(
                null,
                normalizedKey,
                roomRefId,
                actor,
                actorUserId,
                "History cleared",
                "CLEAR",
                now,
                ""
        );
        messagingTemplate.convertAndSend("/topic/room/" + normalizedKey, clearEvent);

        return ResponseEntity.ok(deleted);
    }

    @DeleteMapping("/messages/{id}")
    public ResponseEntity<?> deleteMessage(
            @PathVariable Long id,
            @RequestParam(required = false) String roomId,
            @RequestParam(required = false) String username
    ) {
        if (roomId != null && !roomId.isBlank()) {
            String normalizedKey = roomService.normalizeKey(roomId);
            Optional<Room> roomOpt = roomService.findByRoomKey(normalizedKey);
            if (roomOpt.isPresent() && roomOpt.get().isPrivate()) {
                User requester = findUser(username);
                if (!roomService.isHost(roomOpt.get(), requester)) {
                    return ResponseEntity.status(HttpStatus.FORBIDDEN)
                            .body(Map.of("error", "only the room host can delete messages in a private room"));
                }
            }
        }

        if (!chatService.deleteMessageById(id)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }

    private Optional<User> findUserOptional(String username) {
        if (username == null || username.isBlank()) {
            return Optional.empty();
        }
        return userRepository.findByUsername(username.trim().toLowerCase(Locale.ROOT));
    }

    private User findUser(String username) {
        return findUserOptional(username).orElse(null);
    }
}