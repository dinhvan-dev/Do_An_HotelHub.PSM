package com.hotelhub.booking.repository;

import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.BookingStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface BookingRepository extends JpaRepository<Booking, String> {

    /**
     * Tìm đơn đặt phòng theo ID (không tải kèm danh sách phòng con)
     */
    @Query("SELECT b FROM Booking b WHERE b.bookingId = :id AND b.deleted = false")
    Optional<Booking> findByIdAndDeletedFalse(@Param("id") String id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Booking b WHERE b.bookingId = :id AND b.deleted = false")
    Optional<Booking> findByIdForUpdate(@Param("id") String id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Booking b WHERE b.bookingCode = :code AND b.deleted = false")
    Optional<Booking> findByBookingCodeForUpdate(@Param("code") String bookingCode);

    /**
     * Tải trọn vẹn đơn đặt phòng cùng danh sách items bằng EntityGraph đã khai báo ở Booking.java
     * Triệt tiêu N+1 Query khi xem chi tiết hoặc in hóa đơn
     */
    @EntityGraph(value = "Booking.withItems", type = EntityGraph.EntityGraphType.LOAD)
    @Query("SELECT b FROM Booking b WHERE b.bookingId = :id AND b.deleted = false")
    Optional<Booking> findByIdWithItems(@Param("id") String id);

    @EntityGraph(value = "Booking.withItems", type = EntityGraph.EntityGraphType.LOAD)
    @Query("SELECT b FROM Booking b WHERE b.bookingId = :id AND b.guestId = :guestId AND b.deleted = false")
    Optional<Booking> findOwnedWithItems(@Param("id") String id, @Param("guestId") String guestId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Booking b WHERE b.bookingId = :id AND b.guestId = :guestId AND b.deleted = false")
    Optional<Booking> findOwnedForUpdate(@Param("id") String id, @Param("guestId") String guestId);

    /**
     * Tra cứu theo mã đặt phòng hiển thị (VD: BK-20261010-8921) kèm danh sách items
     */
    @EntityGraph(value = "Booking.withItems", type = EntityGraph.EntityGraphType.LOAD)
    Optional<Booking> findByBookingCodeAndDeletedFalse(String bookingCode);

    /**
     * Kiểm tra sự tồn tại của mã đặt phòng (dùng khi sinh mã ngẫu nhiên)
     */
    boolean existsByBookingCodeAndDeletedFalse(String bookingCode);

    boolean existsByGuestIdAndStatusInAndDeletedFalse(String guestId, List<BookingStatus> activeStatuses);

    long countByGuestIdAndStatusInAndDeletedFalse(String guestId, List<BookingStatus> activeStatuses);

    List<Booking> findByStatusAndDeletedFalseAndCreatedAtBefore(BookingStatus status, java.time.Instant threshold);

    @Query("""
        select b.bookingId from Booking b where b.deleted = false
        and b.status = com.hotelhub.booking.domain.BookingStatus.CONFIRMED
        and b.checkInDate <= :today
        """)
    List<String> findArrivalCandidates(@Param("today") LocalDate today);

    @EntityGraph(value = "Booking.withItems", type = EntityGraph.EntityGraphType.LOAD)
    @Query("""
        select b from Booking b where b.deleted = false and b.guestId = :guestId
        and ((b.status = com.hotelhub.booking.domain.BookingStatus.CONFIRMED
                and (b.checkInDate <= :tomorrow or b.createdAt >= :since))
          or (b.status = com.hotelhub.booking.domain.BookingStatus.PENDING and b.createdAt >= :since)
          or (b.status in (com.hotelhub.booking.domain.BookingStatus.NO_SHOW,
                           com.hotelhub.booking.domain.BookingStatus.CANCELLED) and b.cancelledAt >= :since))
        order by coalesce(b.cancelledAt, b.createdAt) desc, b.bookingId
        """)
    List<Booking> findGuestNotices(@Param("guestId") String guestId, @Param("tomorrow") LocalDate tomorrow,
                                   @Param("since") java.time.Instant since);

    long countByDeletedFalse();

    long countByStatusAndDeletedFalse(BookingStatus status);

    @EntityGraph(value = "Booking.withItems", type = EntityGraph.EntityGraphType.LOAD)
    @Query("""
        SELECT b FROM Booking b
        WHERE b.deleted = false
          AND b.status NOT IN (com.hotelhub.booking.domain.BookingStatus.CANCELLED, com.hotelhub.booking.domain.BookingStatus.NO_SHOW)
          AND b.checkInDate < :toDate
          AND b.checkOutDate > :fromDate
    """)
    List<Booking> findActiveBookingsOverlapping(
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate
    );

    @EntityGraph(value = "Booking.withItems", type = EntityGraph.EntityGraphType.LOAD)
    @Query("""
        SELECT b FROM Booking b
        WHERE b.deleted = false
          AND b.status NOT IN (com.hotelhub.booking.domain.BookingStatus.CANCELLED, com.hotelhub.booking.domain.BookingStatus.NO_SHOW)
    """)
    List<Booking> findAllActiveNonCancelledWithItems();

    List<Booking> findAllByGuestIdAndDeletedFalseOrderByCreatedAtDesc(String guestId);

    @EntityGraph(value = "Booking.withItems", type = EntityGraph.EntityGraphType.LOAD)
    @Query(
            value = """
                SELECT b FROM Booking b
                WHERE b.guestId = :guestId
                  AND b.deleted = false
                  AND (:status IS NULL OR b.status = :status)
            """,
            countQuery = """
                SELECT COUNT(b.bookingId) FROM Booking b
                WHERE b.guestId = :guestId
                  AND b.deleted = false
                  AND (:status IS NULL OR b.status = :status)
            """
    )
    Page<Booking> findMyBookings(
            @Param("guestId") String guestId,
            @Param("status") BookingStatus status,
            Pageable pageable
    );

    @Query(
            value = """
    SELECT b FROM Booking b 
    LEFT JOIN com.hotelhub.guest.domain.Guest g ON b.guestId = g.guestId
    WHERE b.deleted = false
    AND (:status IS NULL OR b.status = :status)
    AND (CAST(:checkInFrom AS LocalDate) IS NULL OR b.checkInDate >= :checkInFrom)
    AND (CAST(:checkInTo AS LocalDate) IS NULL OR b.checkInDate <= :checkInTo)
    AND (
        CAST(:keyword AS String) IS NULL OR CAST(:keyword AS String) = ''
        OR LOWER(b.bookingCode) LIKE LOWER(CONCAT('%', CAST(:keyword AS String), '%'))
        OR LOWER(g.fullName) LIKE LOWER(CONCAT('%', CAST(:keyword AS String), '%'))
        OR g.phoneNumber LIKE CONCAT('%', CAST(:keyword AS String), '%')
    )
""",
            countQuery = """
    SELECT COUNT(b.bookingId) FROM Booking b 
    LEFT JOIN com.hotelhub.guest.domain.Guest g ON b.guestId = g.guestId
    WHERE b.deleted = false
    AND (:status IS NULL OR b.status = :status)
    AND (CAST(:checkInFrom AS LocalDate) IS NULL OR b.checkInDate >= :checkInFrom)
    AND (CAST(:checkInTo AS LocalDate) IS NULL OR b.checkInDate <= :checkInTo)
    AND (
        CAST(:keyword AS String) IS NULL OR CAST(:keyword AS String) = ''
        OR LOWER(b.bookingCode) LIKE LOWER(CONCAT('%', CAST(:keyword AS String), '%'))
        OR LOWER(g.fullName) LIKE LOWER(CONCAT('%', CAST(:keyword AS String), '%'))
        OR g.phoneNumber LIKE CONCAT('%', CAST(:keyword AS String), '%')
    )
"""
    )
    Page<Booking> searchBookings(
            @Param("keyword") String keyword,
            @Param("status") BookingStatus status,
            @Param("checkInFrom") LocalDate checkInFrom,
            @Param("checkInTo") LocalDate checkInTo,
            Pageable pageable
    );



}
