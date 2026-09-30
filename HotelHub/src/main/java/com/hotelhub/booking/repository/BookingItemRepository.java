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
import java.util.UUID;

@Repository
public interface BookingItemRepository extends JpaRepository<BookingItem, UUID> {

    List<BookingItem> findAllByBookingIdAndDeletedFalse(UUID bookingId);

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
            @Param("roomTypeId") UUID roomTypeId,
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
          AND (:excludeBookingItemId IS NULL OR bi.id <> :excludeBookingItemId)
          AND b.status IN :statuses
          AND b.checkInDate < :checkOutDate
          AND b.checkOutDate > :checkInDate
          AND b.deleted = false
          AND bi.deleted = false
    """)
    boolean existsConflictingRoomAssignment(
            @Param("roomId") UUID roomId,
            @Param("excludeBookingItemId") UUID excludeBookingItemId,
            @Param("statuses") Collection<BookingStatus> statuses,
            @Param("checkInDate") LocalDate checkInDate,
            @Param("checkOutDate") LocalDate checkOutDate
    );
}