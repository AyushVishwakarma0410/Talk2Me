package com.example.demo.Repository;

import com.example.demo.Model.Room;
import com.example.demo.Model.RoomMember;
import java.util.List;
import java.util.Optional;

import com.example.demo.Model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoomMemberRepository extends JpaRepository<RoomMember, Long> {

    boolean existsByRoom_IdAndUser_Id(Long roomId, Long userId);

    Optional<RoomMember> findByRoom_IdAndUser_Id(Long roomId, Long userId);

    List<RoomMember> findByRoom_Id(Long roomId);

    List<RoomMember> findByUser_Id(Long userId);

    @Modifying
    @Query("DELETE FROM RoomMember rm WHERE rm.room.id = :roomId AND rm.user.id = :userId")
    int deleteByRoomIdAndUserId(@Param("roomId") Long roomId, @Param("userId") Long userId);

    boolean existsByRoomAndUser(Room room, User user);
}