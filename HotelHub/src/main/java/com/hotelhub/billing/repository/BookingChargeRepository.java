package com.hotelhub.billing.repository;

import com.hotelhub.billing.domain.BookingCharge;
import com.hotelhub.billing.enums.ChargeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;

@Repository
public interface BookingChargeRepository extends JpaRepository<BookingCharge, String> {

    List<BookingCharge> findByBookingIdAndDeletedFalse(String bookingId);

    List<BookingCharge> findByBookingIdAndChargeTypeAndDeletedFalse(String bookingId, ChargeType chargeType);

    @Query("SELECT COUNT(a.bookingChargeId) FROM BookingCharge a WHERE a.bookingId = :bookingId AND a.deleted = false")
    long countChargeByBookingId(@Param("bookingId") String bookingId);

    @Query("SELECT COALESCE(SUM(c.amount), 0) FROM BookingCharge c WHERE c.bookingId = :bookingId AND c.deleted = false")
    BigDecimal sumAmountByBookingId(@Param("bookingId") String bookingId);
}
