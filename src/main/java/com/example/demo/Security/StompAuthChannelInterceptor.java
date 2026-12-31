package com.example.demo.Security;

import com.example.demo.Repository.RoomMemberRepository;
import com.example.demo.Repository.RoomRepository;
import com.example.demo.Repository.UserRepository;
import io.jsonwebtoken.JwtException;
import java.security.Principal;
import java.util.List;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

@Component
public class StompAuthChannelInterceptor implements ChannelInterceptor {

    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final RoomRepository roomRepository;
    private final RoomMemberRepository roomMemberRepository;

    public StompAuthChannelInterceptor(
            JwtService jwtService,
            UserRepository userRepository,
            RoomRepository roomRepository,
            RoomMemberRepository roomMemberRepository
    ) {
        this.jwtService = jwtService;
        this.userRepository = userRepository;
        this.roomRepository = roomRepository;
        this.roomMemberRepository = roomMemberRepository;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) {
            return message;
        }

        if (StompCommand.CONNECT.equals(accessor.getCommand())) {
            String authHeader = accessor.getFirstNativeHeader("Authorization");
            if (authHeader == null || !authHeader.startsWith("Bearer ")) {
                throw new IllegalArgumentException("Missing Bearer token on STOMP CONNECT");
            }
            String token = authHeader.substring(7).trim();
            try {
                String username = jwtService.extractUsernameIfValidAccessToken(token);
                var user = userRepository.findByUsername(username)
                        .orElseThrow(() -> new IllegalArgumentException("Unknown user"));
                var auth = new UsernamePasswordAuthenticationToken(
                        user.getUsername(),
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_USER"))
                );
                accessor.setUser(auth);
            } catch (JwtException ex) {
                throw new IllegalArgumentException("Invalid or expired JWT on STOMP CONNECT", ex);
            }
        } else if (StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
            String destination = accessor.getDestination();
            Principal principal = accessor.getUser();
            if (destination != null && destination.startsWith("/topic/room/")) {
                if (principal == null) {
                    throw new IllegalArgumentException("Unauthenticated STOMP subscription");
                }
                String roomKey = destination.substring("/topic/room/".length());
                var room = roomRepository.findByRoomKey(roomKey)
                        .orElseThrow(() -> new IllegalArgumentException("Room not found: " + roomKey));
                var user = userRepository.findByUsername(principal.getName())
                        .orElseThrow(() -> new IllegalArgumentException("User not found"));
                if (!roomMemberRepository.existsByRoomAndUser(room, user)) {
                    throw new IllegalArgumentException("Not a member of room: " + roomKey);
                }
            }
        }
        return message;
    }
}