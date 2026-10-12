package com.hotelhub.billing.repository;

import com.hotelhub.billing.domain.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, String> {

    List<Payment> findByBookingIdAndDeletedFalse(String bookingId);

    boolean existsByPaymentCodeAndDeletedFalse(String paymentCode);

    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM Payment p WHERE p.bookingId = :bookingId AND p.paymentStatus = com.hotelhub.billing.enums.PaymentStatus.COMPLETED AND p.deleted = false")
    BigDecimal sumPaidAmountByBookingId(@Param("bookingId") String bookingId);
}
