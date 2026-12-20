package com.example.demo.Controller;

import com.example.demo.Model.ChatMessage;
import com.example.demo.Service.ChatService;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;
import java.util.Map;

@RestController
public class ChatController {

    private final ChatService chatService;
    private final SimpMessagingTemplate messagingTemplate;

    public ChatController(ChatService chatService,
                          SimpMessagingTemplate messagingTemplate) {
        this.chatService = chatService;
        this.messagingTemplate = messagingTemplate;
    }

    @GetMapping("/history")
    public List<ChatMessage> getHistory(@RequestParam(defaultValue = "general") String roomId) {
        return chatService.getHistoryForRoom(roomId);
    }

    @MessageMapping("/chat/{roomId}/send")
    public void sendMessage(@DestinationVariable String roomId, @Payload ChatMessage message) {
        message.setRoomId(roomId);
        message.setType(ChatMessage.MessageType.CHAT);
        chatService.processMessage(message);

        messagingTemplate.convertAndSend("/topic/room/" + message.getRoomId(), message);
    }



    @MessageMapping("/chat/{roomId}/addUser")
    public void addUser(@DestinationVariable String roomId,
                        @Payload ChatMessage message,
                        SimpMessageHeaderAccessor headerAccessor) {
        String normalizedRoom = (roomId == null || roomId.isBlank())
                ? "general"
                : roomId.trim().toLowerCase();

        Map<String, Object> sessionAttrs = headerAccessor.getSessionAttributes();
        if (sessionAttrs != null) {
            sessionAttrs.put("username", message.getSender());
            sessionAttrs.put("roomId", normalizedRoom);
        }

        message.setRoomId(normalizedRoom);
        message.setType(ChatMessage.MessageType.JOIN);
        message.setContent(message.getSender() + " joined #" + normalizedRoom + "!");

        chatService.processMessage(message);
        messagingTemplate.convertAndSend("/topic/room/" + message.getRoomId(), message);
    }

    @DeleteMapping("/history")
    public ResponseEntity<Long> clearHistory(@RequestParam(defaultValue = "general") String roomId) {
        long deleted = chatService.clearHistoryForRoom(roomId);
        return ResponseEntity.ok(deleted);
    }

    @DeleteMapping("/messages/{id}")
    public ResponseEntity<Void> deleteMessage(@PathVariable Long id) {
        if (!chatService.deleteMessageById(id)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }
}