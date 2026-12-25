package com.example.demo.Controller;

import com.example.demo.Dto.ChatMessageDto;
import com.example.demo.Dto.RoomDtos.CreateRoomRequest;
import com.example.demo.Dto.RoomDtos.EnterPrivateRoomRequest;
import com.example.demo.Dto.RoomDtos.EnterRoomRequest;
import com.example.demo.Dto.RoomDtos.EnterRoomResponse;
import com.example.demo.Dto.RoomDtos.JoinRoomRequest;
import com.example.demo.Dto.RoomDtos.MarkReadRequest;
import com.example.demo.Dto.RoomDtos.MemberResponse;
import com.example.demo.Dto.RoomDtos.RoomResponse;
import com.example.demo.Dto.RoomDtos.RotateCodeRequest;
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
    public List<RoomResponse> listRooms(@RequestParam(required = false) String username) {
        roomService.ensureDefaultRoom();
        User user = findUser(username);
        return roomService.listVisibleRooms(user).stream()
                .map(room -> toRoomResponse(room, user))
                .toList();
    }

    @GetMapping("/search")
    public ResponseEntity<?> searchRoom(
            @RequestParam String code,
            @RequestParam(defaultValue = "public") String scope,
            @RequestParam(required = false) String username
    ) {
        if (code == null || code.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "room code is required"));
        }

        String normalizedScope = scope == null ? "public" : scope.trim().toLowerCase(Locale.ROOT);
        if ("private".equals(normalizedScope)) {
            return ResponseEntity.ok(List.of());
        }

        User user = findUser(username);
        List<SearchRoomResponse> result = roomService.searchPublicRooms(code).stream()
                .map(room -> toSearchResponse(room, user))
                .toList();
        return ResponseEntity.ok(result);
    }

    @PostMapping("/enter-private")
    public ResponseEntity<?> enterPrivateRoom(@RequestBody EnterPrivateRoomRequest request) {
        if (request == null
                || isBlank(request.username())
                || isBlank(request.code())
                || isBlank(request.hostUsername())
                || isBlank(request.joinCode())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "username, room code, host username, and join code are required"));
        }

        User user = findUser(request.username());
        if (user == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "user not found"));
        }

        RoomService.EnterResult enterResult = roomService.enterPrivateRoom(
                request.code(),
                request.hostUsername(),
                request.joinCode(),
                user
        );

        if (enterResult.status() != RoomService.EnterStatus.OK) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "invalid room code, host username, or join code"));
        }

        return buildEnterResponse(enterResult, user);
    }

    @PostMapping("/{roomKey}/leave")
    public ResponseEntity<?> leaveRoom(
            @PathVariable String roomKey,
            @RequestBody JoinRoomRequest request
    ) {
        if (request == null || isBlank(request.username())) {
            return ResponseEntity.badRequest().body(Map.of("error", "username is required"));
        }

        User user = findUser(request.username());
        if (user == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "user not found"));
        }

        Optional<Room> roomOpt = roomService.findByRoomKey(roomKey);
        if (roomOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "room not found"));
        }

        Room room = roomOpt.get();
        if (roomService.isHost(room, user)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "host cannot leave a private room without transferring ownership"));
        }

        boolean left = roomService.leaveRoom(room.getRoomKey(), user);
        if (left) {
            ChatMessage leaveMsg = new ChatMessage();
            leaveMsg.setSender(user.getUsername());
            leaveMsg.setSenderUser(user);
            leaveMsg.setRoomId(room.getRoomKey());
            leaveMsg.setType(ChatMessage.MessageType.LEAVE);
            leaveMsg.setContent(user.getUsername() + " left #" + room.getName() + "!");

            ChatMessageDto savedDto = chatService.processAndMapMessage(leaveMsg);
            messagingTemplate.convertAndSend("/topic/room/" + savedDto.roomId(), savedDto);
        }

        return ResponseEntity.ok(Map.of(
                "roomKey", room.getRoomKey(),
                "code", room.getCode(),
                "username", user.getUsername(),
                "left", left
        ));
    }

    @PostMapping
    public ResponseEntity<?> createRoom(@RequestBody CreateRoomRequest request) {
        String rawCode = (request != null && request.code() != null && !request.code().isBlank())
                ? request.code()
                : (request != null ? request.name() : null);
        if (rawCode == null || rawCode.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "room name is required"));
        }

        User creator = findUser(request.creatorUsername());
        if (request.isPrivate() && creator == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "host account is required for private rooms"));
        }

        Room room = roomService.createRoomInstance(
                rawCode,
                request.name(),
                creator,
                request.isPrivate()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(toRoomResponse(room, creator));
    }

    @PostMapping("/{roomKey}/enter")
    public ResponseEntity<?> enterRoom(
            @PathVariable String roomKey,
            @RequestBody EnterRoomRequest request
    ) {
        if (request == null || isBlank(request.username())) {
            return ResponseEntity.badRequest().body(Map.of("error", "username is required"));
        }

        User user = findUser(request.username());
        if (user == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "user not found"));
        }

        RoomService.EnterResult enterResult = roomService.enterRoomWithCode(roomKey, request.code(), user);
        return switch (enterResult.status()) {
            case NOT_FOUND -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "room not found"));
            case INVALID_CODE -> ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "invalid special code"));
            case OK -> buildEnterResponse(enterResult, user);
        };
    }

    private ResponseEntity<?> buildEnterResponse(RoomService.EnterResult enterResult, User user) {
        Room room = enterResult.room();
        RoomMember member = enterResult.joinResult().member();
        boolean firstTimeJoin = enterResult.joinResult().firstTimeJoin();

        if (firstTimeJoin) {
            ChatMessage joinMsg = new ChatMessage();
            joinMsg.setSender(user.getUsername());
            joinMsg.setSenderUser(user);
            joinMsg.setRoomId(room.getRoomKey());
            joinMsg.setType(ChatMessage.MessageType.JOIN);
            joinMsg.setContent(user.getUsername() + " joined #" + room.getName() + "!");

            ChatMessageDto savedDto = chatService.processAndMapMessage(joinMsg);
            messagingTemplate.convertAndSend("/topic/room/" + savedDto.roomId(), savedDto);
        }

        return ResponseEntity.ok(new EnterRoomResponse(
                room.getRoomKey(),
                room.getCode(),
                user.getUsername(),
                member.getRole(),
                firstTimeJoin,
                member.getLastReadMessageId()
        ));
    }

    @PostMapping("/{roomKey}/rotate-code")
    public ResponseEntity<?> rotateCode(
            @PathVariable String roomKey,
            @RequestBody RotateCodeRequest request
    ) {
        if (request == null || isBlank(request.username())) {
            return ResponseEntity.badRequest().body(Map.of("error", "username is required"));
        }
        User requester = findUser(request.username());
        if (requester == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "user not found"));
        }

        try {
            Optional<Room> updated = roomService.rotateJoinCode(roomKey, requester);
            if (updated.isEmpty()) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "room not found"));
            }
            Room room = updated.get();
            return ResponseEntity.ok(new RotateCodeResponse(
                    room.getRoomKey(),
                    room.getCode(),
                    requester.getUsername(),
                    room.getJoinCode()
            ));
        } catch (SecurityException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", ex.getMessage()));
        }
    }

    @GetMapping("/{roomKey}/unread")
    public ResponseEntity<?> getUnread(
            @PathVariable String roomKey,
            @RequestParam String username
    ) {
        User user = findUser(username);
        if (user == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "user not found"));
        }

        String normalizedKey = roomService.normalizeKey(roomKey);
        long unread = roomService.getUnreadCount(normalizedKey, user);
        return ResponseEntity.ok(new UnreadResponse(normalizedKey, user.getUsername(), unread));
    }

    @PostMapping("/{roomKey}/read")
    public ResponseEntity<?> markRead(
            @PathVariable String roomKey,
            @RequestBody MarkReadRequest request
    ) {
        if (request == null || isBlank(request.username()) || request.messageId() == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "username and messageId are required"));
        }

        User user = findUser(request.username());
        if (user == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "user not found"));
        }

        return roomService.markAsRead(roomKey, user, request.messageId())
                .<ResponseEntity<?>>map(member -> ResponseEntity.ok(toMemberResponse(member, user)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "room not found")));
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private User findUser(String username) {
        if (username == null || username.isBlank()) {
            return null;
        }
        return userRepository.findByUsername(username.trim().toLowerCase(Locale.ROOT)).orElse(null);
    }

    private RoomResponse toRoomResponse(Room room, User requester) {
        String hostUsername = room.getCreatedBy() != null ? room.getCreatedBy().getUsername() : null;
        boolean exposeJoinCode = roomService.isHost(room, requester);
        return new RoomResponse(
                room.getId(),
                room.getRoomKey(),
                room.getCode(),
                room.getName(),
                room.isPrivate(),
                room.isPrivate(),
                hostUsername,
                exposeJoinCode ? room.getJoinCode() : null,
                room.getCreatedAt()
        );
    }

    private SearchRoomResponse toSearchResponse(Room room, User user) {
        boolean isHost = roomService.isHost(room, user);
        boolean isMember = roomService.isMember(room, user);
        String hostUsername = room.getCreatedBy() != null ? room.getCreatedBy().getUsername() : null;
        return new SearchRoomResponse(
                room.getId(),
                room.getRoomKey(),
                room.getCode(),
                room.getName(),
                room.isPrivate(),
                room.isPrivate(),
                hostUsername,
                isMember,
                isHost
        );
    }

    private MemberResponse toMemberResponse(RoomMember member, User user) {
        return new MemberResponse(
                user.getId(),
                user.getUsername(),
                member.getRole(),
                member.getLastReadMessageId(),
                member.getLastReadAt()
        );
    }
}