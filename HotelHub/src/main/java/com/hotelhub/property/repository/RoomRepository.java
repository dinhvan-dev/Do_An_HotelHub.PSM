package com.hotelhub.property.repository;

import com.hotelhub.property.domain.Room;
import com.hotelhub.property.domain.RoomStatus;
import com.hotelhub.property.domain.RoomType;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface RoomRepository extends JpaRepository<Room, String>, JpaSpecificationExecutor<Room> {

    // Eager fetch RoomType & RoomCategory khi tìm theo ID để mapper không bị Lazy Exception
    @EntityGraph(attributePaths = {"roomType", "roomType.roomCategory", "resortZone"})
    @Query("SELECT r FROM Room r WHERE r.roomId = :id AND r.deleted = false")
    Optional<Room> findByIdAndDeletedFalse(@Param("id") String id);    

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Room r WHERE r.roomId = :id AND r.deleted = false")
    Optional<Room> findByIdForUpdate(@Param("id") String id);

    // Eager fetch RoomType & RoomCategory khi tìm theo số phòng để mapper không bị Lazy Exception
    @EntityGraph(attributePaths = {"roomType", "roomType.roomCategory", "resortZone"})
    Optional<Room> findByRoomNumberAndDeletedFalse(String roomNumber);

    @EntityGraph(attributePaths = {"roomType", "resortZone"})
    List<Room> findAllByRoomIdInAndDeletedFalse(Collection<String> roomIds);

    boolean existsByRoomNumberAndDeletedFalse(String roomNumber);

    @Query("SELECT COUNT(r) > 0 FROM Room r WHERE r.roomNumber = :roomNumber AND r.roomId <> :id AND r.deleted = false")
    boolean existsByRoomNumberAndIdNotAndDeletedFalse(@Param("roomNumber") String roomNumber, @Param("id") String id);

    @Query("SELECT COUNT(r) FROM Room r WHERE r.roomType.roomTypeId = :roomTypeId AND r.active = true AND r.deleted = false")
    Long countByRoomTypeIdAndActiveTrueAndDeletedFalse(@Param("roomTypeId") String roomTypeId);

    /**
     * Đếm số phòng vật lý đang hoạt động và KHÔNG ở trạng thái bảo trì (MAINTENANCE)
     */
    @Query("SELECT COUNT(r) FROM Room r WHERE r.roomType.roomTypeId = :roomTypeId AND r.status <> :excludedStatus AND r.active = true AND r.deleted = false")
    Long countByRoomTypeIdAndStatusNotAndActiveTrueAndDeletedFalse(
            @Param("roomTypeId") String roomTypeId,
            @Param("excludedStatus") RoomStatus excludedStatus
    );

    /**
     * Tìm phòng khả dụng: Phải đang ACTIVE và chưa bị xóa (kèm RoomType & RoomCategory)
     * Sắp xếp tự nhiên theo Tầng -> Độ dài số phòng -> Số phòng
     */
    @EntityGraph(attributePaths = {"roomType", "roomType.roomCategory", "resortZone"})
    @Query("SELECT r FROM Room r WHERE r.roomType.roomTypeId = :roomTypeId AND r.status = :status AND r.active = true AND r.deleted = false ORDER BY r.floor ASC, LENGTH(r.roomNumber) ASC, r.roomNumber ASC")
    List<Room> findByRoomTypeIdAndStatusAndActiveTrueAndDeletedFalse(@Param("roomTypeId") String roomTypeId, @Param("status") RoomStatus status);

    @Query("SELECT COUNT(r) FROM Room r WHERE r.roomType.roomTypeId = :roomTypeId AND r.deleted = false")
    long countByRoomTypeIdAndDeletedFalse(@Param("roomTypeId") String roomTypeId);

    /**
     * Tải danh sách phòng kèm luôn RoomType & RoomCategory trong 1 QUERY DUY NHẤT (Chống N+1)
     */
    @EntityGraph(attributePaths = {"roomType", "roomType.roomCategory", "resortZone"})
    @Query("SELECT r FROM Room r " +
            "WHERE (:status IS NULL OR r.status = :status) " +
            "AND (:floor IS NULL OR r.floor = :floor) " +
            "AND (:roomTypeId IS NULL OR r.roomType.roomTypeId = :roomTypeId) " +
            "AND (:zoneId IS NULL OR r.resortZone.id = :zoneId) " +
            "AND r.deleted = false")
    Page<Room> searchRooms(
            @Param("status") RoomStatus status,
            @Param("floor") Integer floor,
            @Param("roomTypeId") String roomTypeId,
            @Param("zoneId") String zoneId,
            Pageable pageable
    );

    default Page<Room> searchRooms(RoomStatus status, Integer floor, String roomTypeId, Pageable pageable) {
        return searchRooms(status, floor, roomTypeId, null, pageable);
    }

    long countByDeletedFalse();

    long countByActiveTrueAndDeletedFalse();

    long countByActiveTrueAndDeletedFalseAndStatus(RoomStatus status);

    long countByStatusAndDeletedFalse(RoomStatus status);

    @EntityGraph(attributePaths = {"roomType", "roomType.roomCategory", "resortZone"})
    @Query("SELECT r FROM Room r " +
            "WHERE (:status IS NULL OR r.status = :status) " +
            "AND (:floor IS NULL OR r.floor = :floor) " +
            "AND (:roomTypeId IS NULL OR r.roomType.roomTypeId = :roomTypeId) " +
            "AND r.deleted = false AND r.active = true " +
            "ORDER BY r.floor ASC, LENGTH(r.roomNumber) ASC, r.roomNumber ASC")
    List<Room> findRoomsForFloorPlan(
            @Param("status") RoomStatus status,
            @Param("floor") Integer floor,
            @Param("roomTypeId") String roomTypeId
    );

    /**
     * Danh sách phòng công khai thuộc 1 Loại phòng đang mở bán (phục vụ khách xem ảnh & hướng nhìn từng phòng)
     */
    @EntityGraph(attributePaths = {"roomType"})
    @Query("SELECT r FROM Room r " +
            "WHERE r.roomType.roomTypeId = :roomTypeId " +
            "AND r.active = true AND r.deleted = false " +
            "AND r.roomType.active = true AND r.roomType.deleted = false " +
            "ORDER BY r.floor ASC, LENGTH(r.roomNumber) ASC, r.roomNumber ASC")
    List<Room> findPublicShowcaseRoomsByRoomType(@Param("roomTypeId") String roomTypeId);

    /**
     * Batch-load toàn bộ phòng vật lý đang hoạt động (trừ trạng thái bảo trì) cho nhiều Loại phòng trong 1 truy vấn
     * phục vụ tra cứu phòng trống và cho phép khách chọn đúng số phòng khi đặt.
     */
    @EntityGraph(attributePaths = {"roomType", "resortZone"})
    @Query("SELECT r FROM Room r " +
            "WHERE r.roomType.roomTypeId IN :roomTypeIds " +
            "AND r.status <> :excludedStatus " +
            "AND r.active = true AND r.deleted = false " +
            "ORDER BY r.floor ASC, LENGTH(r.roomNumber) ASC, r.roomNumber ASC")
    List<Room> findActiveRoomsByRoomTypeIdsAndStatusNot(
            @Param("roomTypeIds") Collection<String> roomTypeIds,
            @Param("excludedStatus") RoomStatus excludedStatus
    );


    /**
     * Đếm số lượng phòng gom nhóm theo trạng thái chỉ trong 1 câu SQL duy nhất
     */
    @Query("SELECT r.status, COUNT(r) FROM Room r WHERE r.deleted = false AND r.active = true GROUP BY r.status")
    List<Object[]> countRoomsGroupedByStatus();


}
