package com.example.demo.Controller;

import com.example.demo.Dto.ChatMessageDto;
import com.example.demo.Dto.RoomDtos.CreateRoomRequest;
import com.example.demo.Dto.RoomDtos.EnterPrivateRoomRequest;
import com.example.demo.Dto.RoomDtos.EnterRoomRequest;
import com.example.demo.Dto.RoomDtos.EnterRoomResponse;
import com.example.demo.Dto.RoomDtos.MarkReadRequest;
import com.example.demo.Dto.RoomDtos.MemberResponse;
import com.example.demo.Dto.RoomDtos.RoomResponse;
import com.example.demo.Dto.RoomDtos.RotateCodeResponse;
import com.example.demo.Dto.RoomDtos.SearchRoomResponse;
import com.example.demo.Dto.RoomDtos.UnreadResponse;
import com.example.demo.Model.ChatMessage;
import com.example.demo.Model.Room;
import com.example.demo.Model.RoomMember;
import com.example.demo.Model.User;
import com.example.demo.Repository.UserRepository;
import com.example.demo.Service.ChatService;
import com.example.demo.Service.RoomService;
import java.security.Principal;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/rooms")
public class RoomController {

    private final RoomService roomService;
    private final UserRepository userRepository;
    private final ChatService chatService;
    private final SimpMessagingTemplate messagingTemplate;

    public RoomController(
            RoomService roomService,
            UserRepository userRepository,
            ChatService chatService,
            SimpMessagingTemplate messagingTemplate
    ) {
        this.roomService = roomService;
        this.userRepository = userRepository;
        this.chatService = chatService;
        this.messagingTemplate = messagingTemplate;
    }

    @GetMapping
    public List<RoomResponse> listRooms(Principal principal) {
        User user = currentUser(principal);
        roomService.ensureDefaultRoom();
        return roomService.listVisibleRooms(user).stream()
                .map(room -> toRoomResponse(room, user))
                .toList();
    }

    @GetMapping("/search")
    public ResponseEntity<?> searchRoom(
            @RequestParam String code,
            @RequestParam(defaultValue = "public") String scope,
            Principal principal
    ) {
        User user = currentUser(principal);
        if (isBlank(code)) {
            return error(HttpStatus.BAD_REQUEST, "room code is required");
        }
        if ("private".equalsIgnoreCase(scope.trim())) {
            return ResponseEntity.ok(List.of());
        }
        return ResponseEntity.ok(roomService.searchPublicRooms(code).stream()
                .map(room -> toSearchResponse(room, user))
                .toList());
    }

    @PostMapping("/enter-private")
    public ResponseEntity<?> enterPrivateRoom(
            @RequestBody EnterPrivateRoomRequest request,
            Principal principal
    ) {
        User user = currentUser(principal);
        if (request == null || isBlank(request.code())
                || isBlank(request.hostUsername()) || isBlank(request.joinCode())) {
            return error(HttpStatus.BAD_REQUEST, "room code, host username, and join code are required");
        }

        RoomService.EnterResult result = roomService.enterPrivateRoom(
                request.code(), request.hostUsername(), request.joinCode(), user);
        if (result.status() != RoomService.EnterStatus.OK) {
            return error(HttpStatus.FORBIDDEN, "invalid room code, host username, or join code");
        }
        return buildEnterResponse(result, user);
    }

    @PostMapping("/{roomKey}/leave")
    public ResponseEntity<?> leaveRoom(@PathVariable String roomKey, Principal principal) {
        User user = currentUser(principal);
        Optional<Room> roomOpt = roomService.findByRoomKey(roomKey);
        if (roomOpt.isEmpty()) {
            return error(HttpStatus.NOT_FOUND, "room not found");
        }
        Room room = roomOpt.get();
        if (roomService.isHost(room, user)) {
            return error(HttpStatus.CONFLICT,
                    "host cannot leave a private room without transferring ownership");
        }

        boolean left = roomService.leaveRoom(room.getRoomKey(), user);
        if (left) {
            announce(room, user, ChatMessage.MessageType.LEAVE, "left");
        }
        return ResponseEntity.ok(Map.of(
                "roomKey", room.getRoomKey(),
                "code", room.getCode(),
                "username", user.getUsername(),
                "left", left
        ));
    }

    @PostMapping
    public ResponseEntity<?> createRoom(
            @RequestBody CreateRoomRequest request,
            Principal principal
    ) {
        User creator = currentUser(principal);
        String rawCode = request == null ? null
                : (!isBlank(request.code()) ? request.code() : request.name());
        if (isBlank(rawCode)) {
            return error(HttpStatus.BAD_REQUEST, "room name is required");
        }

        Room room = roomService.createRoomInstance(
                rawCode, request.name(), creator, request.isPrivate());
        return ResponseEntity.status(HttpStatus.CREATED).body(toRoomResponse(room, creator));
    }

    @PostMapping("/{roomKey}/enter")
    public ResponseEntity<?> enterRoom(
            @PathVariable String roomKey,
            @RequestBody(required = false) EnterRoomRequest request,
            Principal principal
    ) {
        User user = currentUser(principal);
        String code = request == null ? null : request.code();
        RoomService.EnterResult result = roomService.enterRoomWithCode(roomKey, code, user);
        return switch (result.status()) {
            case NOT_FOUND -> error(HttpStatus.NOT_FOUND, "room not found");
            case INVALID_CODE -> error(HttpStatus.FORBIDDEN, "invalid special code");
            case OK -> buildEnterResponse(result, user);
        };
    }

    @PostMapping("/{roomKey}/rotate-code")
    public ResponseEntity<?> rotateCode(@PathVariable String roomKey, Principal principal) {
        User requester = currentUser(principal);
        try {
            Optional<Room> updated = roomService.rotateJoinCode(roomKey, requester);
            if (updated.isEmpty()) {
                return error(HttpStatus.NOT_FOUND, "room not found");
            }
            Room room = updated.get();
            return ResponseEntity.ok(new RotateCodeResponse(
                    room.getRoomKey(), room.getCode(), requester.getUsername(), room.getJoinCode()));
        } catch (SecurityException ex) {
            return error(HttpStatus.FORBIDDEN, ex.getMessage());
        }
    }

    @GetMapping("/{roomKey}/unread")
    public ResponseEntity<?> getUnread(@PathVariable String roomKey, Principal principal) {
        User user = currentUser(principal);
        String key = roomService.normalizeKey(roomKey);
        return ResponseEntity.ok(new UnreadResponse(
                key, user.getUsername(), roomService.getUnreadCount(key, user)));
    }

    @PostMapping("/{roomKey}/read")
    public ResponseEntity<?> markRead(
            @PathVariable String roomKey,
            @RequestBody MarkReadRequest request,
            Principal principal
    ) {
        User user = currentUser(principal);
        if (request == null || request.messageId() == null) {
            return error(HttpStatus.BAD_REQUEST, "messageId is required");
        }
        return roomService.markAsRead(roomKey, user, request.messageId())
                .<ResponseEntity<?>>map(member -> ResponseEntity.ok(toMemberResponse(member, user)))
                .orElseGet(() -> error(HttpStatus.NOT_FOUND, "room not found"));
    }

    private ResponseEntity<?> buildEnterResponse(RoomService.EnterResult result, User user) {
        Room room = result.room();
        RoomMember member = result.joinResult().member();
        boolean firstTimeJoin = result.joinResult().firstTimeJoin();
        if (firstTimeJoin) {
            announce(room, user, ChatMessage.MessageType.JOIN, "joined");
        }
        return ResponseEntity.ok(new EnterRoomResponse(
                room.getRoomKey(), room.getCode(), user.getUsername(),
                member.getRole(), firstTimeJoin, member.getLastReadMessageId()));
    }

    private void announce(Room room, User user, ChatMessage.MessageType type, String verb) {
        ChatMessage message = new ChatMessage();
        message.setSender(user.getUsername());
        message.setSenderUser(user);
        message.setRoomId(room.getRoomKey());
        message.setType(type);
        message.setContent(user.getUsername() + " " + verb + " #" + room.getName() + "!");

        ChatMessageDto saved = chatService.processAndMapMessage(message);
        messagingTemplate.convertAndSend("/topic/room/" + saved.roomId(), saved);
    }

    private User currentUser(Principal principal) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return userRepository.findByUsername(principal.getName().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private ResponseEntity<?> error(HttpStatus status, String text) {
        return ResponseEntity.status(status).body(Map.of("error", text));
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private RoomResponse toRoomResponse(Room room, User requester) {
        String hostUsername = room.getCreatedBy() != null ? room.getCreatedBy().getUsername() : null;
        return new RoomResponse(
                room.getId(), room.getRoomKey(), room.getCode(), room.getName(),
                room.isPrivate(), room.isPrivate(), hostUsername,
                roomService.isHost(room, requester) ? room.getJoinCode() : null,
                room.getCreatedAt());
    }

    private SearchRoomResponse toSearchResponse(Room room, User user) {
        String hostUsername = room.getCreatedBy() != null ? room.getCreatedBy().getUsername() : null;
        return new SearchRoomResponse(
                room.getId(), room.getRoomKey(), room.getCode(), room.getName(),
                room.isPrivate(), room.isPrivate(), hostUsername,
                roomService.isMember(room, user), roomService.isHost(room, user));
    }

    private MemberResponse toMemberResponse(RoomMember member, User user) {
        return new MemberResponse(
                user.getId(), user.getUsername(), member.getRole(),
                member.getLastReadMessageId(), member.getLastReadAt());
    }
}
