package com.example.demo.Service;

import com.example.demo.Model.Room;
import com.example.demo.Model.RoomMember;
import com.example.demo.Model.User;
import com.example.demo.Repository.ChatRepository;
import com.example.demo.Repository.RoomMemberRepository;
import com.example.demo.Repository.RoomRepository;
import com.example.demo.Repository.UserRepository;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class RoomService {

    public static final String DEFAULT_ROOM_KEY = "general";
    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final String KEY_ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    public record JoinResult(RoomMember member, boolean firstTimeJoin) {}

    public enum EnterStatus {
        OK,
        NOT_FOUND,
        INVALID_CODE
    }

    public record EnterResult(EnterStatus status, Room room, JoinResult joinResult) {}

    private final RoomRepository roomRepository;
    private final RoomMemberRepository roomMemberRepository;
    private final UserRepository userRepository;
    private final ChatRepository chatRepository;
    private final TransactionTemplate requiresNewTx;

    public RoomService(
            RoomRepository roomRepository,
            RoomMemberRepository roomMemberRepository,
            UserRepository userRepository,
            ChatRepository chatRepository,
            PlatformTransactionManager transactionManager
    ) {
        this.roomRepository = roomRepository;
        this.roomMemberRepository = roomMemberRepository;
        this.userRepository = userRepository;
        this.chatRepository = chatRepository;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public String normalizeKey(String key) {
        if (key == null || key.isBlank()) {
            return DEFAULT_ROOM_KEY;
        }
        return key.trim().toLowerCase(Locale.ROOT);
    }

    public String normalizeCode(String code) {
        if (code == null || code.isBlank()) {
            return DEFAULT_ROOM_KEY;
        }
        return code.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9_-]+", "-")
                .replaceAll("^-+|-+$", "");
    }

    private String generateUniqueJoinCode() {
        for (int attempt = 0; attempt < 25; attempt++) {
            StringBuilder sb = new StringBuilder(8);
            for (int i = 0; i < 8; i++) {
                sb.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
            }
            String candidate = sb.toString();
            if (!roomRepository.existsByJoinCodeIgnoreCase(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Could not generate a unique join code");
    }

    private String generateUniqueRoomKey(String baseCode) {
        if (DEFAULT_ROOM_KEY.equals(baseCode) && !roomRepository.existsByRoomKey(DEFAULT_ROOM_KEY)) {
            return DEFAULT_ROOM_KEY;
        }
        String prefix = (baseCode == null || baseCode.isBlank()) ? "room" : baseCode;
        if (prefix.length() > 48) {
            prefix = prefix.substring(0, 48);
        }
        for (int attempt = 0; attempt < 25; attempt++) {
            StringBuilder suffix = new StringBuilder(5);
            for (int i = 0; i < 5; i++) {
                suffix.append(KEY_ALPHABET.charAt(RANDOM.nextInt(KEY_ALPHABET.length())));
            }
            String candidate = prefix + "-" + suffix;
            if (!roomRepository.existsByRoomKey(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Could not generate a unique room key");
    }

    @Transactional
    public Room ensureDefaultRoom() {
        Optional<Room> existing = roomRepository.findByRoomKey(DEFAULT_ROOM_KEY);
        if (existing.isPresent()) {
            return existing.get();
        }
        List<Room> byCode = roomRepository.findAllByCodeOrderByCreatedAtAsc(DEFAULT_ROOM_KEY);
        if (!byCode.isEmpty()) {
            Room room = byCode.get(0);
            if (room.getRoomKey() == null || room.getRoomKey().isBlank()) {
                room.setRoomKey(DEFAULT_ROOM_KEY);
                return roomRepository.saveAndFlush(room);
            }
            return room;
        }
        Room room = new Room(DEFAULT_ROOM_KEY, DEFAULT_ROOM_KEY, "General", null, false);
        return roomRepository.saveAndFlush(room);
    }

    @Transactional
    public Room createRoomInstance(String code, String name, User creator, boolean isPrivate) {
        String normalizedCode = normalizeCode(code);
        if (normalizedCode.isBlank()) {
            normalizedCode = "room";
        }
        String displayName = (name == null || name.isBlank()) ? normalizedCode : name.trim();

        for (int attempt = 0; attempt < 5; attempt++) {
            String roomKey = generateUniqueRoomKey(normalizedCode);
            Room room = new Room(roomKey, normalizedCode, displayName, creator, isPrivate);
            if (isPrivate) {
                room.setJoinCode(generateUniqueJoinCode());
            }
            try {
                Room saved = roomRepository.saveAndFlush(room);
                if (creator != null && creator.getId() != null) {
                    String role = isPrivate ? "HOST" : "MEMBER";
                    ensureMembershipInCurrentTx(saved, creator, role);
                }
                return saved;
            } catch (DataIntegrityViolationException ex) {
                if (attempt == 4) {
                    throw ex;
                }
            }
        }
        throw new IllegalStateException("Could not create room instance");
    }

    private RoomMember ensureMembershipInCurrentTx(Room room, User user, String role) {
        Optional<RoomMember> existing = roomMemberRepository.findByRoom_IdAndUser_Id(room.getId(), user.getId());
        if (existing.isPresent()) {
            RoomMember member = existing.get();
            if (isHost(room, user) && !"HOST".equalsIgnoreCase(member.getRole())) {
                member.setRole("HOST");
                return roomMemberRepository.save(member);
            }
            return member;
        }
        String effectiveRole = isHost(room, user)
                ? "HOST"
                : ((role == null || role.isBlank()) ? "MEMBER" : role.trim().toUpperCase(Locale.ROOT));
        RoomMember member = new RoomMember(room, user, effectiveRole);
        return roomMemberRepository.saveAndFlush(member);
    }

    @Transactional(readOnly = true)
    public Optional<Room> findByRoomKey(String roomKey) {
        return roomRepository.findByRoomKey(normalizeKey(roomKey));
    }

    @Transactional(readOnly = true)
    public Optional<Room> findByJoinCode(String joinCode) {
        if (joinCode == null || joinCode.isBlank()) {
            return Optional.empty();
        }
        return roomRepository.findByJoinCodeIgnoreCase(joinCode.trim());
    }

    @Transactional(readOnly = true)
    public List<Room> findAllByCode(String code) {
        return roomRepository.findAllByCodeOrderByCreatedAtAsc(normalizeCode(code));
    }

    @Transactional(readOnly = true)
    public List<Room> searchPublicRooms(String code) {
        String normalizedCode = normalizeCode(code);
        if (normalizedCode.isBlank()) {
            return List.of();
        }
        Optional<Room> byKey = roomRepository.findByRoomKey(normalizeKey(code));
        if (byKey.isPresent() && !byKey.get().isPrivate()) {
            return List.of(byKey.get());
        }
        return roomRepository.findAllByCodeOrderByCreatedAtAsc(normalizedCode).stream()
                .filter(room -> !room.isPrivate())
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Room> listVisibleRooms(User user) {
        Long userId = (user != null) ? user.getId() : null;
        return roomRepository.findVisibleRoomsForUser(userId);
    }

    @Transactional(readOnly = true)
    public boolean isHost(Room room, User user) {
        if (room == null || user == null || user.getId() == null) {
            return false;
        }
        return room.getCreatedBy() != null && user.getId().equals(room.getCreatedBy().getId());
    }

    @Transactional(readOnly = true)
    public boolean isMember(Room room, User user) {
        if (room == null || room.getId() == null || user == null || user.getId() == null) {
            return false;
        }
        if (isHost(room, user)) {
            return true;
        }
        return roomMemberRepository.findByRoom_IdAndUser_Id(room.getId(), user.getId()).isPresent();
    }

    @Transactional(readOnly = true)
    public boolean canAccessRoom(String roomKey, User user) {
        Optional<Room> roomOpt = findByRoomKey(roomKey);
        if (roomOpt.isEmpty()) {
            return false;
        }
        Room room = roomOpt.get();
        if (!room.isPrivate()) {
            return true;
        }
        return isMember(room, user);
    }

    @Transactional
    public EnterResult enterRoomWithCode(String roomKey, String suppliedCode, User user) {
        Optional<Room> roomOpt = findByRoomKey(roomKey);
        if (roomOpt.isEmpty()) {
            return new EnterResult(EnterStatus.NOT_FOUND, null, null);
        }

        Room room = roomOpt.get();
        boolean host = isHost(room, user);
        boolean existingMember = roomMemberRepository.findByRoom_IdAndUser_Id(room.getId(), user.getId()).isPresent();

        if (room.isPrivate() && !host && !existingMember) {
            String expected = room.getJoinCode() == null ? "" : room.getJoinCode().trim();
            String provided = suppliedCode == null ? "" : suppliedCode.trim();
            if (expected.isEmpty() || !expected.equalsIgnoreCase(provided)) {
                return new EnterResult(EnterStatus.INVALID_CODE, room, null);
            }
        }

        String role = host ? "HOST" : "MEMBER";
        JoinResult result = joinRoomWithStatus(room.getRoomKey(), user, role);
        return new EnterResult(EnterStatus.OK, room, result);
    }

    @Transactional
    public EnterResult enterPrivateRoom(String code, String hostUsername, String joinCode, User user) {
        if (user == null || user.getId() == null) {
            return new EnterResult(EnterStatus.NOT_FOUND, null, null);
        }
        String normalizedCode = normalizeCode(code);
        String normalizedHost = (hostUsername == null) ? "" : hostUsername.trim().toLowerCase(Locale.ROOT);
        String suppliedCode = (joinCode == null) ? "" : joinCode.trim();

        if (normalizedCode.isBlank() || normalizedHost.isEmpty() || suppliedCode.isEmpty()) {
            return new EnterResult(EnterStatus.INVALID_CODE, null, null);
        }

        List<Room> matches = roomRepository.findPrivateRoomsByCodeAndHostUsername(normalizedCode, normalizedHost).stream()
                .filter(Room::isPrivate)
                .filter(room -> room.getJoinCode() != null && room.getJoinCode().trim().equalsIgnoreCase(suppliedCode))
                .toList();

        if (matches.size() != 1) {
            return new EnterResult(EnterStatus.INVALID_CODE, null, null);
        }

        Room room = matches.get(0);
        boolean host = isHost(room, user);
        String role = host ? "HOST" : "MEMBER";
        JoinResult result = joinRoomWithStatus(room.getRoomKey(), user, role);
        return new EnterResult(EnterStatus.OK, room, result);
    }

    @Transactional
    public Optional<Room> rotateJoinCode(String roomKey, User requester) {
        if (requester == null || requester.getId() == null) {
            return Optional.empty();
        }
        Optional<Room> roomOpt = findByRoomKey(roomKey);
        if (roomOpt.isEmpty()) {
            return Optional.empty();
        }
        Room room = roomOpt.get();
        if (!isHost(room, requester)) {
            throw new SecurityException("Only the room host can rotate the join code.");
        }
        room.setPrivate(true);
        room.setJoinCode(generateUniqueJoinCode());
        return Optional.of(roomRepository.saveAndFlush(room));
    }

    public JoinResult joinRoomWithStatus(String roomKey, User user, String role) {
        if (user == null || user.getId() == null) {
            throw new IllegalArgumentException("User must be persisted before joining a room.");
        }

        String normalizedKey = normalizeKey(roomKey);
        Room room = roomRepository.findByRoomKey(normalizedKey)
                .orElseThrow(() -> new IllegalArgumentException("Room not found: " + normalizedKey));

        Long roomId = room.getId();
        Long userId = user.getId();

        Optional<RoomMember> existing = roomMemberRepository.findByRoom_IdAndUser_Id(roomId, userId);
        if (existing.isPresent()) {
            RoomMember member = existing.get();
            if (isHost(room, user) && !"HOST".equalsIgnoreCase(member.getRole())) {
                member.setRole("HOST");
                member = roomMemberRepository.save(member);
            }
            return new JoinResult(member, false);
        }

        String effectiveRole = isHost(room, user)
                ? "HOST"
                : ((role == null || role.isBlank()) ? "MEMBER" : role.trim().toUpperCase(Locale.ROOT));

        try {
            RoomMember saved = requiresNewTx.execute(status -> {
                Room managedRoom = roomRepository.getReferenceById(roomId);
                User managedUser = userRepository.getReferenceById(userId);
                RoomMember member = new RoomMember(managedRoom, managedUser, effectiveRole);
                return roomMemberRepository.saveAndFlush(member);
            });
            return new JoinResult(saved, true);
        } catch (DataIntegrityViolationException ex) {
            RoomMember current = roomMemberRepository.findByRoom_IdAndUser_Id(roomId, userId)
                    .orElseThrow(() -> ex);
            return new JoinResult(current, false);
        }
    }

    public RoomMember joinRoom(String roomKey, User user, String role) {
        return joinRoomWithStatus(roomKey, user, role).member();
    }

    @Transactional
    public Optional<RoomMember> markAsRead(String roomKey, User user, Long messageId) {
        if (user == null || user.getId() == null) {
            throw new IllegalArgumentException("User must be persisted to update read receipts.");
        }
        if (messageId == null || messageId < 0) {
            throw new IllegalArgumentException("messageId must be non-negative.");
        }

        String normalizedKey = normalizeKey(roomKey);
        Optional<Room> roomOpt = roomRepository.findByRoomKey(normalizedKey);
        if (roomOpt.isEmpty()) {
            return Optional.empty();
        }
        Room room = roomOpt.get();
        if (room.isPrivate() && !isMember(room, user)) {
            return Optional.empty();
        }
        RoomMember member = roomMemberRepository.findByRoom_IdAndUser_Id(room.getId(), user.getId())
                .orElseGet(() -> joinRoom(normalizedKey, user, "MEMBER"));

        Long currentCursor = member.getLastReadMessageId();
        if (currentCursor == null || messageId > currentCursor) {
            member.setLastReadMessageId(messageId);
            member.setLastReadAt(LocalDateTime.now());
            return Optional.of(roomMemberRepository.save(member));
        }
        return Optional.of(member);
    }

    @Transactional(readOnly = true)
    public long getUnreadCount(String roomKey, User user) {
        String normalizedKey = normalizeKey(roomKey);
        Optional<Room> roomOpt = roomRepository.findByRoomKey(normalizedKey);
        if (roomOpt.isEmpty()) {
            return 0L;
        }
        if (roomOpt.get().isPrivate() && !isMember(roomOpt.get(), user)) {
            return 0L;
        }

        if (user == null || user.getId() == null) {
            return chatRepository.countByRoomId(normalizedKey);
        }

        Optional<RoomMember> memberOpt = roomMemberRepository.findByRoom_IdAndUser_Id(
                roomOpt.get().getId(),
                user.getId()
        );
        if (memberOpt.isEmpty() || memberOpt.get().getLastReadMessageId() == null) {
            return chatRepository.countByRoomId(normalizedKey);
        }

        return chatRepository.countByRoomIdAndIdGreaterThan(
                normalizedKey,
                memberOpt.get().getLastReadMessageId()
        );
    }

    @Transactional
    public boolean leaveRoom(String roomKey, User user) {
        if (user == null) {
            return false;
        }
        String normalizedKey = normalizeKey(roomKey);
        Optional<Room> roomOpt = roomRepository.findByRoomKey(normalizedKey);
        if (roomOpt.isEmpty()) {
            return false;
        }

        Room room = roomOpt.get();
        if (isHost(room, user)) {
            throw new IllegalStateException("host cannot leave a private room without transferring ownership");
        }

        return roomMemberRepository.deleteByRoomIdAndUserId(room.getId(), user.getId()) > 0;
    }
}