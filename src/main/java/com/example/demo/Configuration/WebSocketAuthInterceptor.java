package com.example.demo.Configuration;

import com.example.demo.Model.Room;
import com.example.demo.Model.User;
import com.example.demo.Repository.UserRepository;
import com.example.demo.Security.JwtService;
import com.example.demo.Service.RoomService;
import java.security.Principal;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
public class WebSocketAuthInterceptor implements ChannelInterceptor {

    // No wildcards: the simple broker would otherwise match many rooms at once
    private static final Pattern ROOM_TOPIC = Pattern.compile("^/topic/room/([^/*?{}]+)$");

    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final RoomService roomService;

    public WebSocketAuthInterceptor(
            JwtService jwtService, UserRepository userRepository, RoomService roomService) {
        this.jwtService = jwtService;
        this.userRepository = userRepository;
        this.roomService = roomService;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor =
                MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }

        StompCommand command = accessor.getCommand();
        if (command == StompCommand.CONNECT || command == StompCommand.STOMP) {
            authenticate(accessor);
        } else if (command == StompCommand.SUBSCRIBE) {
            authorizeSubscription(accessor.getUser(), accessor.getDestination());
        } else if (command == StompCommand.SEND) {
            String destination = accessor.getDestination();
            // Clients must not publish straight to the broker
            if (accessor.getUser() == null || destination == null || !destination.startsWith("/app/")) {
                throw new IllegalArgumentException("Send not allowed");
            }
        }
        return message;
    }

    private void authenticate(StompHeaderAccessor accessor) {
        String header = accessor.getFirstNativeHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw new IllegalArgumentException("Authentication required");
        }
        String username = jwtService.extractUsernameIfValidAccessToken(header.substring(7).trim());
        if (userRepository.findByUsername(username).isEmpty()) {
            throw new IllegalArgumentException("Unknown user");
        }
        accessor.setUser(new UsernamePasswordAuthenticationToken(username, null, List.of()));
    }

    private void authorizeSubscription(Principal principal, String destination) {
        Matcher matcher = ROOM_TOPIC.matcher(destination == null ? "" : destination);
        if (principal == null || !matcher.matches()) {
            throw new IllegalArgumentException("Subscription not allowed");
        }
        User user = userRepository.findByUsername(principal.getName()).orElseThrow();
        Room room = roomService.findByRoomKey(matcher.group(1))
                .orElseThrow(() -> new IllegalArgumentException("Unknown room"));
        if (room.isPrivate() && !roomService.isMember(room, user)) {
            throw new IllegalArgumentException("Not a member of this room");
        }
    }
}
