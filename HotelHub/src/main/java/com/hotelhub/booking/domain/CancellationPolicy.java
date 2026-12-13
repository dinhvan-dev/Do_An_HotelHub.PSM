package com.hotelhub.booking.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public final class CancellationPolicy {
    private CancellationPolicy() {}

    public static Instant freeUntil(LocalDate date, LocalTime time) {
        return date == null ? null : CheckInPolicy.arrival(date, time).minusSeconds(30 * 60);
    }

    public static BigDecimal lateFee(List<BookingItem> items) {
        BigDecimal oneNight = items.stream().filter(item -> !item.isDeleted())
                .map(BookingItem::getNightlyRate).reduce(BigDecimal.ZERO, BigDecimal::add);
        return oneNight.multiply(new BigDecimal("0.30")).setScale(0, RoundingMode.HALF_UP);
    }

    public static BigDecimal refundable(Booking booking, BigDecimal netPaid, Instant at) {
        if (booking.getStatus() == BookingStatus.NO_SHOW || CheckInPolicy.expired(booking, at)) {
            return BigDecimal.ZERO;
        }
        Instant cutoff = freeUntil(booking.getCheckInDate(), booking.getExpectedCheckInTime());
        BigDecimal fee = cutoff != null && at.isAfter(cutoff) ? lateFee(booking.getItems()) : BigDecimal.ZERO;
        return netPaid.subtract(fee).max(BigDecimal.ZERO);
    }
}
