package com.hotelhub.billing.repository;

import com.hotelhub.billing.domain.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, String> {

    List<Payment> findByBookingIdAndDeletedFalse(String bookingId);

    Optional<Payment> findByPaymentCodeAndDeletedFalse(String paymentCode);

    boolean existsByPaymentCodeAndDeletedFalse(String paymentCode);

    @Query("""
        SELECT COUNT(p) > 0 FROM Payment p
        WHERE p.bookingId = :bookingId AND p.deleted = false AND p.createdAt >= :since
          AND p.paymentType = com.hotelhub.billing.enums.PaymentType.SETTLEMENT
          AND p.paymentMethod = com.hotelhub.billing.enums.PaymentMethod.VN_PAY
          AND p.paymentStatus = com.hotelhub.billing.enums.PaymentStatus.PENDING
    """)
    boolean existsPendingVnPaySettlement(@Param("bookingId") String bookingId, @Param("since") Instant since);

    // 1. Tính tổng tiền khách đã nạp vào (loại trừ các khoản hoàn)
    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM Payment p " +
            "WHERE p.bookingId = :bookingId " +
            "AND p.paymentType != com.hotelhub.billing.enums.PaymentType.REFUND " +
            "AND p.paymentStatus = com.hotelhub.billing.enums.PaymentStatus.COMPLETED " +
            "AND p.deleted = false")
    BigDecimal sumGrossPaidAmountByBookingId(@Param("bookingId") String bookingId);


    // 2. Tính tổng tiền khách sạn đã chi hoàn cho khách
    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM Payment p " +
            "WHERE p.bookingId = :bookingId " +
            "AND p.paymentType = com.hotelhub.billing.enums.PaymentType.REFUND " +
            "AND p.paymentStatus = com.hotelhub.billing.enums.PaymentStatus.COMPLETED " +
            "AND p.deleted = false"
    )
    BigDecimal sumRefundedAmountByBookingId(@Param("bookingId") String bookingId);


    @Query("SELECT COALESCE(SUM(" +
            "CASE WHEN p.paymentType = com.hotelhub.billing.enums.PaymentType.REFUND " +
            "THEN -p.amount " +
            "ELSE p.amount " +
            "END" +
            "), 0)" +
            "FROM Payment p " +
            "WHERE p.bookingId = :bookingId " +
            "AND p.paymentStatus = com.hotelhub.billing.enums.PaymentStatus.COMPLETED " +
            "AND p.deleted = false "
    )
    BigDecimal sumNetPaidAmountByBookingId(@Param("bookingId") String bookingId);

    default BigDecimal sumPaidAmountByBookingId(String bookingId)
    {
        return sumNetPaidAmountByBookingId(bookingId);
    }

    @Query("SELECT " +
            "  COALESCE(SUM(CASE WHEN p.paymentType != com.hotelhub.billing.enums.PaymentType.REFUND THEN p.amount ELSE 0 END), 0) AS grossPaid, " +
            "  COALESCE(SUM(CASE WHEN p.paymentType = com.hotelhub.billing.enums.PaymentType.REFUND THEN p.amount ELSE 0 END), 0) AS totalRefunded, " +
            "  COALESCE(SUM(CASE WHEN p.paymentType = com.hotelhub.billing.enums.PaymentType.REFUND THEN -p.amount ELSE p.amount END), 0) AS netPaid " +
            "FROM Payment p " +
            "WHERE p.bookingId = :bookingId " +
            "  AND p.paymentStatus = com.hotelhub.billing.enums.PaymentStatus.COMPLETED " +
            "  AND p.deleted = false")
    PaymentSummaryProjection getPaymentSummaryByBookingId(@Param("bookingId") String bookingId);

    @Query("""
        SELECT p FROM Payment p 
        WHERE p.createdAt >= :fromTime 
          AND p.createdAt <= :toTime 
          AND (:staffUsername IS NULL OR p.createdBy = :staffUsername)
          AND p.paymentStatus = com.hotelhub.billing.enums.PaymentStatus.COMPLETED
          AND p.deleted = false
        ORDER BY p.createdAt DESC
    """)
    List<Payment> findShiftPayments(
            @Param("fromTime") java.time.Instant fromTime,
            @Param("toTime") java.time.Instant toTime,
            @Param("staffUsername") String staffUsername
    );

    @Query("""
        SELECT p.bookingId, COALESCE(SUM(
            CASE WHEN p.paymentType = com.hotelhub.billing.enums.PaymentType.REFUND
            THEN -p.amount ELSE p.amount END
        ), 0)
        FROM Payment p
        WHERE p.bookingId IN :bookingIds
          AND p.paymentStatus = com.hotelhub.billing.enums.PaymentStatus.COMPLETED
          AND p.deleted = false
        GROUP BY p.bookingId
    """)
    List<Object[]> sumNetPaidByBookingIds(@Param("bookingIds") java.util.Collection<String> bookingIds);
}
