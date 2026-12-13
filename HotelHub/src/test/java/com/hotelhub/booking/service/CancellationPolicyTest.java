package com.hotelhub.booking.service;

import com.hotelhub.booking.domain.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class CancellationPolicyTest {
    private final Booking booking = Booking.builder().status(BookingStatus.CONFIRMED)
            .checkInDate(LocalDate.of(2026, 12, 9)).expectedCheckInTime(LocalTime.of(17, 15))
            .items(List.of(room(1_000_000))).build();
    private final Instant cutoff = Instant.parse("2026-12-09T09:45:00Z");

    private static BookingItem room(long amount) {
        return BookingItem.builder().nightlyRate(BigDecimal.valueOf(amount)).build();
    }

    private void check(Instant at, long paid, long expected) {
        assertEquals(expected, CancellationPolicy.refundable(booking, BigDecimal.valueOf(paid), at).longValueExact());
    }

    @Test void fullRefundIncludesExactCutoff() {
        check(cutoff.minusSeconds(1), 300_000, 300_000);
        check(cutoff, 1_000_000, 1_000_000);
        check(cutoff, 300_000, 300_000);
    }

    @Test void lateCancellationRetainsOnlyThirtyPercentOfOneNight() {
        check(cutoff.plusSeconds(1), 300_000, 0);
        check(cutoff.plusSeconds(1), 1_000_000, 700_000);
        check(cutoff.plusSeconds(1), 900_000, 600_000);
        check(cutoff.plusSeconds(1), 3_000_000, 2_700_000);
        check(cutoff.plusSeconds(1), 0, 0);
        booking.setItems(List.of(room(1_000_000), room(500_000)));
        check(cutoff.plusSeconds(1), 3_000_000, 2_550_000);
    }

    @Test void missedDeadlineForfeitsEverything() {
        check(cutoff.plusSeconds(9_000), 3_000_000, 0);
        booking.setStatus(BookingStatus.NO_SHOW);
        check(cutoff, 1_000_000, 0);
    }
}
