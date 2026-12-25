package EventListener;

import com.example.demo.Model.ChatMessage;
import java.time.LocalDateTime;
import java.util.Map;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

@Component
public class WebSocketEventListener {

    private final SimpMessageSendingOperations messageTemplate;

    public WebSocketEventListener(SimpMessageSendingOperations messageTemplate) {
        this.messageTemplate = messageTemplate;
    }

    @EventListener
    public void handleWebsocketDisconnectListener(SessionDisconnectEvent event) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(event.getMessage());
        Map<String, Object> attrs = accessor.getSessionAttributes();
        if (attrs == null) {
            return;
        }

        String username = (String) attrs.get("username");
        String roomId = (String) attrs.get("roomId");

        if (username != null && roomId != null) {
            ChatMessage leaveMsg = new ChatMessage();
            leaveMsg.setRoomId(roomId);
            leaveMsg.setSender(username);
            leaveMsg.setType(ChatMessage.MessageType.LEAVE);
            leaveMsg.setContent(username + " left #" + roomId + ".");
            leaveMsg.setTimestamp(LocalDateTime.now());

            messageTemplate.convertAndSend("/topic/room/" + roomId, leaveMsg);
        }
    }
}