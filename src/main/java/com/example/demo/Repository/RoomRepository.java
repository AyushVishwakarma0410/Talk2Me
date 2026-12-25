package com.example.demo.Repository;

import com.example.demo.Model.Room;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoomRepository extends JpaRepository<Room, Long> {

    @Query("SELECT r FROM Room r LEFT JOIN FETCH r.createdBy WHERE r.roomKey = :roomKey")
    Optional<Room> findByRoomKey(@Param("roomKey") String roomKey);

    @Query("SELECT r FROM Room r LEFT JOIN FETCH r.createdBy WHERE UPPER(r.joinCode) = UPPER(:joinCode)")
    Optional<Room> findByJoinCodeIgnoreCase(@Param("joinCode") String joinCode);

    boolean existsByRoomKey(String roomKey);

    boolean existsByJoinCodeIgnoreCase(String joinCode);

    @Query("SELECT r FROM Room r LEFT JOIN FETCH r.createdBy WHERE r.code = :code ORDER BY r.createdAt ASC")
    List<Room> findAllByCodeOrderByCreatedAtAsc(@Param("code") String code);

    @Query("""
            SELECT r FROM Room r
            LEFT JOIN FETCH r.createdBy host
            WHERE r.isPrivate = true
              AND LOWER(r.code) = LOWER(:code)
              AND host IS NOT NULL
              AND LOWER(host.username) = LOWER(:hostUsername)
            ORDER BY r.createdAt ASC
            """)
    List<Room> findPrivateRoomsByCodeAndHostUsername(
            @Param("code") String code,
            @Param("hostUsername") String hostUsername
    );

    @Query("SELECT r FROM Room r LEFT JOIN FETCH r.createdBy ORDER BY r.createdAt ASC")
    List<Room> findAllByOrderByCreatedAtAsc();

    @Query("""
            SELECT DISTINCT r FROM Room r
            LEFT JOIN FETCH r.createdBy host
            WHERE r.isPrivate = false
               OR (:userId IS NOT NULL AND host.id = :userId)
               OR (:userId IS NOT NULL AND EXISTS (
                   SELECT 1 FROM RoomMember rm
                   WHERE rm.room.id = r.id AND rm.user.id = :userId
               ))
            ORDER BY r.createdAt ASC
            """)
    List<Room> findVisibleRoomsForUser(@Param("userId") Long userId);
}