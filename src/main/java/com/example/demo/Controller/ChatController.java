package com.example.demo.Controller;

import com.example.demo.Dto.ChatMessageDto;
import com.example.demo.Model.ChatMessage;
import com.example.demo.Model.Room;
import com.example.demo.Model.User;
import com.example.demo.Repository.UserRepository;
import com.example.demo.Service.ChatService;
import com.example.demo.Service.RoomService;
import java.security.Principal;
import java.time.LocalDateTime;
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
import org.springframework.security.core.Authentication;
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
            Authentication authentication
    ) {
        Optional<User> userOpt = findUser(authentication);
        if (userOpt.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "authentication required");
        }

        String key = roomService.normalizeKey(roomId);
        Optional<Room> roomOpt = roomService.findByRoomKey(key);
        if (roomOpt.isPresent() && roomOpt.get().isPrivate()
                && !roomService.isMember(roomOpt.get(), userOpt.get())) {
            return error(HttpStatus.FORBIDDEN, "membership required to view private room history");
        }
        return ResponseEntity.ok(chatService.getHistoryDtoForRoom(key));
    }

    @MessageMapping("/chat/{roomId}/send")
    public void sendMessage(
            @DestinationVariable String roomId,
            @Payload ChatMessage message,
            Principal principal
    ) {
        if (message == null || message.getContent() == null || message.getContent().isBlank()) {
            return;
        }

        Optional<User> userOpt = findUser(principal);
        String key = roomService.normalizeKey(roomId);
        Optional<Room> roomOpt = roomService.findByRoomKey(key);
        if (userOpt.isEmpty() || roomOpt.isEmpty()) {
            return;
        }
        User user = userOpt.get();
        Room room = roomOpt.get();

        boolean allowed = room.isPrivate()
                ? roomService.isMember(room, user)
                : roomService.canAccessRoom(key, user);
        if (!allowed) {
            return;
        }

        // Never save a client-supplied object: it could carry an existing message's id
        ChatMessage outgoing = new ChatMessage();
        outgoing.setContent(message.getContent());
        outgoing.setSender(user.getUsername());
        outgoing.setSenderUser(user);
        outgoing.setRoomId(room.getRoomKey());
        outgoing.setType(ChatMessage.MessageType.CHAT);

        ChatMessageDto saved = chatService.processAndMapMessage(outgoing);
        messagingTemplate.convertAndSend("/topic/room/" + saved.roomId(), saved);
    }

    @MessageMapping("/chat/{roomId}/addUser")
    public void addUser(
            @DestinationVariable String roomId,
            SimpMessageHeaderAccessor headerAccessor,
            Principal principal
    ) {
        Optional<User> userOpt = findUser(principal);
        String key = roomService.normalizeKey(roomId);
        Optional<Room> roomOpt = roomService.findByRoomKey(key);
        if (userOpt.isEmpty() || roomOpt.isEmpty()) {
            return;
        }
        User user = userOpt.get();
        Room room = roomOpt.get();
        if (room.isPrivate() && !roomService.isMember(room, user)) {
            return;
        }

        Map<String, Object> sessionAttrs = headerAccessor.getSessionAttributes();
        if (sessionAttrs != null) {
            sessionAttrs.put("username", user.getUsername());
            sessionAttrs.put("roomId", key);
        }

        String role = roomService.isHost(room, user) ? "HOST" : "MEMBER";
        if (!roomService.joinRoomWithStatus(key, user, role).firstTimeJoin()) {
            return;
        }

        ChatMessage joined = new ChatMessage();
        joined.setSender(user.getUsername());
        joined.setSenderUser(user);
        joined.setRoomId(room.getRoomKey());
        joined.setType(ChatMessage.MessageType.JOIN);
        joined.setContent(user.getUsername() + " joined #" + room.getName() + "!");

        ChatMessageDto saved = chatService.processAndMapMessage(joined);
        messagingTemplate.convertAndSend("/topic/room/" + saved.roomId(), saved);
    }

    @DeleteMapping("/history")
    public ResponseEntity<?> clearHistory(
            @RequestParam(defaultValue = "general") String roomId,
            Authentication authentication
    ) {
        Optional<User> userOpt = findUser(authentication);
        if (userOpt.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "authentication required");
        }
        User requester = userOpt.get();

        String key = roomService.normalizeKey(roomId);
        Optional<Room> roomOpt = roomService.findByRoomKey(key);
        if (roomOpt.isEmpty()) {
            return error(HttpStatus.NOT_FOUND, "room not found");
        }
        Room room = roomOpt.get();
        // Rooms without a host, such as general, can't be cleared by anyone
        if (!roomService.isHost(room, requester)) {
            return error(HttpStatus.FORBIDDEN, "only the room host can clear history");
        }

        long deleted = chatService.clearHistoryForRoom(key);
        ChatMessageDto clearEvent = new ChatMessageDto(
                null, key, room.getId(), requester.getUsername(), requester.getId(),
                "History cleared", "CLEAR", LocalDateTime.now(), "");
        messagingTemplate.convertAndSend("/topic/room/" + key, clearEvent);

        return ResponseEntity.ok(deleted);
    }

    @DeleteMapping("/messages/{id}")
    public ResponseEntity<?> deleteMessage(
            @PathVariable Long id,
            Authentication authentication
    ) {
        Optional<User> userOpt = findUser(authentication);
        if (userOpt.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "authentication required");
        }
        User requester = userOpt.get();

        Optional<ChatMessage> messageOpt = chatService.findMessageById(id);
        if (messageOpt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        ChatMessage message = messageOpt.get();

        boolean isAuthor = requester.getUsername().equals(message.getSender());
        boolean isHost = roomService.findByRoomKey(message.getRoomId())
                .map(room -> roomService.isHost(room, requester))
                .orElse(false);
        if (!isAuthor && !isHost) {
            return error(HttpStatus.FORBIDDEN, "only the author or room host can delete this message");
        }

        chatService.deleteMessageById(id);
        return ResponseEntity.noContent().build();
    }

    private ResponseEntity<?> error(HttpStatus status, String text) {
        return ResponseEntity.status(status).body(Map.of("error", text));
    }

    private Optional<User> findUser(Principal principal) {
        if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
            return Optional.empty();
        }
        return userRepository.findByUsername(principal.getName().trim().toLowerCase(Locale.ROOT));
    }
}