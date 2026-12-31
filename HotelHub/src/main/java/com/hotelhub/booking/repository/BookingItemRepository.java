package com.hotelhub.booking.repository;

import com.hotelhub.booking.domain.BookingItem;
import com.hotelhub.booking.domain.BookingStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

@Repository
public interface BookingItemRepository extends JpaRepository<BookingItem, String> {

    @Query("""
        SELECT COUNT(i) > 0 FROM BookingItem i JOIN i.booking b
        WHERE i.roomId = :roomId AND b.status IN :statuses
          AND i.deleted = false AND b.deleted = false
    """)
    boolean hasRoomAssignment(@Param("roomId") String roomId,
                              @Param("statuses") Collection<BookingStatus> statuses);

    @Query("SELECT bi FROM BookingItem bi WHERE bi.booking.bookingId = :bookingId AND bi.deleted = false")
    List<BookingItem> findAllByBookingIdAndDeletedFalse(@Param("bookingId") String bookingId);

    @Query("SELECT bi FROM BookingItem bi WHERE bi.booking.bookingId IN :bookingIds AND bi.deleted = false")
    List<BookingItem> findAllByBookingIdInAndDeletedFalse(@Param("bookingIds") Collection<String> bookingIds);

    /**
     * VŨ KHÍ CHỐNG OVERBOOKING HOÀN HẢO:
     * Đếm số phòng đang bị chiếm giữ theo danh sách trạng thái truyền động từ Service (kể cả PENDING giữ chỗ).
     */
    @Query("""
        SELECT COUNT(bi) FROM BookingItem bi
        JOIN bi.booking b
        WHERE bi.roomTypeId = :roomTypeId
           AND b.status IN :statuses
          AND b.checkInDate < :checkOutDate
          AND b.checkOutDate > :checkInDate
          AND b.deleted = false
          AND bi.deleted = false
    """)
    long countBookedRoomsByRoomTypeAndDateRange(
            @Param("roomTypeId") String roomTypeId,
            @Param("statuses") Collection<BookingStatus> statuses,
            @Param("checkInDate") LocalDate checkInDate,
            @Param("checkOutDate") LocalDate checkOutDate
    );

    /**
     * VŨ KHÍ CHỐNG GÁN TRÙNG PHÒNG VẬT LÝ AN TOÀN TUYỆT ĐỐI:
     * Vá triệt để lỗi tam trị SQL (Three-Valued Logic) và dùng cú pháp CASE WHEN chuẩn JPQL.
     */
    @Query("""
        SELECT CASE WHEN COUNT(bi) > 0 THEN true ELSE false END FROM BookingItem bi
        JOIN bi.booking b
        WHERE bi.roomId = :roomId
          AND (:excludeBookingItemId IS NULL OR bi.bookingItemId <> :excludeBookingItemId)
          AND b.status IN :statuses
          AND b.checkInDate < :checkOutDate
          AND b.checkOutDate > :checkInDate
          AND b.deleted = false
          AND bi.deleted = false
    """)
    boolean existsConflictingRoomAssignment(
            @Param("roomId") String roomId,
            @Param("excludeBookingItemId") String excludeBookingItemId,
            @Param("statuses") Collection<BookingStatus> statuses,
            @Param("checkInDate") LocalDate checkInDate,
            @Param("checkOutDate") LocalDate checkOutDate
    );

    /**
     * Truy vấn gom (Batch Query) toàn bộ roomId đang bị trùng lịch trong khoảng ngày để triệt tiêu N+1 lúc Auto-Assign.
     */
    @Query("""
        SELECT DISTINCT bi.roomId FROM BookingItem bi
        JOIN bi.booking b
        WHERE bi.roomId IN :roomIds
          AND b.status IN :statuses
          AND b.checkInDate < :checkOutDate
          AND b.checkOutDate > :checkInDate
          AND b.deleted = false
          AND bi.deleted = false
    """)
    List<String> findConflictingRoomIds(
            @Param("roomIds") Collection<String> roomIds,
            @Param("statuses") Collection<BookingStatus> statuses,
            @Param("checkInDate") LocalDate checkInDate,
            @Param("checkOutDate") LocalDate checkOutDate
    );

    /**
     * Tương tự findConflictingRoomIds nhưng loại trừ chính đơn đặt phòng hiện tại
     * (tránh việc phòng mà khách đã chọn trước trong đơn tự xung đột với chính nó khi gợi ý Check-in).
     */
    @Query("""
        SELECT DISTINCT bi.roomId FROM BookingItem bi
        JOIN bi.booking b
        WHERE bi.roomId IN :roomIds
          AND (:excludeBookingId IS NULL OR b.bookingId <> :excludeBookingId)
          AND b.status IN :statuses
          AND b.checkInDate < :checkOutDate
          AND b.checkOutDate > :checkInDate
          AND b.deleted = false
          AND bi.deleted = false
    """)
    List<String> findConflictingRoomIdsExcludingBooking(
            @Param("roomIds") Collection<String> roomIds,
            @Param("excludeBookingId") String excludeBookingId,
            @Param("statuses") Collection<BookingStatus> statuses,
            @Param("checkInDate") LocalDate checkInDate,
            @Param("checkOutDate") LocalDate checkOutDate
    );
}
