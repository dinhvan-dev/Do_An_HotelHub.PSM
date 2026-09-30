package com.hotelhub.property.repository;

import com.hotelhub.property.domain.Room;
import com.hotelhub.property.domain.RoomStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface RoomRepository extends JpaRepository<Room, UUID>, JpaSpecificationExecutor<Room> {

    // Eager fetch RoomType khi tìm theo ID để mapper không bị Lazy Exception
    @EntityGraph(attributePaths = {"roomType"})
    Optional<Room> findByIdAndDeletedFalse(UUID id);    

    // Eager fetch RoomType khi tìm theo số phòng để mapper không bị Lazy Exception
    @EntityGraph(attributePaths = {"roomType"})
    Optional<Room> findByRoomNumberAndDeletedFalse(String roomNumber);

    boolean existsByRoomNumberAndDeletedFalse(String roomNumber);

    boolean existsByRoomNumberAndIdNotAndDeletedFalse(String roomNumber, UUID id);

    Long countByRoomTypeIdAndActiveTrueAndDeletedFalse(UUID roomTypeId);

    /**
     * Tìm phòng khả dụng: Phải đang ACTIVE và chưa bị xóa
     */
    List<Room> findByRoomTypeIdAndStatusAndActiveTrueAndDeletedFalse(UUID roomTypeId, RoomStatus status);

    long countByRoomTypeIdAndDeletedFalse(UUID roomTypeId);

    

    /**
     * Tải danh sách phòng kèm luôn RoomType trong 1 QUERY DUY NHẤT (Chống N+1)
     */
    @EntityGraph(attributePaths = {"roomType"})
    @Query("SELECT r FROM Room r " +
            "WHERE (:status IS NULL OR r.status = :status) " +
            "AND (:floor IS NULL OR r.floor = :floor) " +
            "AND (:roomTypeId IS NULL OR r.roomType.id = :roomTypeId) " +
            "AND r.deleted = false")
    Page<Room> searchRooms(
            @Param("status") RoomStatus status,
            @Param("floor") Integer floor,
            @Param("roomTypeId") UUID roomTypeId,
            Pageable pageable
    );
}