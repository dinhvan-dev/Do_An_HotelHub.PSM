package com.hotelhub.booking.service;

import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.domain.CheckInPolicy;
import com.hotelhub.booking.repository.BookingRepository;
import com.hotelhub.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.*;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CheckInExpirationTest {
    private final LocalDate day = LocalDate.of(2026, 12, 9);

    @Test
    void reminderAndDeadlineUseHotelTime() {
        Instant reminder = Instant.parse("2026-12-09T06:00:00Z");
        assertNull(CheckInPolicy.notice(BookingStatus.CONFIRMED, day, null, reminder.minusSeconds(1), true));
        String message = CheckInPolicy.notice(BookingStatus.CONFIRMED, day, null, reminder, true);
        assertTrue(message.contains("14:00"));
        assertTrue(message.contains("16:00"));
        assertTrue(message.contains("không được hoàn lại"));
        assertNull(CheckInPolicy.notice(BookingStatus.CHECKED_IN, day, null, reminder, true));
        Booking booking = Booking.builder().checkInDate(day).build();
        Instant cutoff = Instant.parse("2026-12-09T09:00:00Z");
        assertFalse(CheckInPolicy.expired(booking, cutoff.minusSeconds(1)));
        assertTrue(CheckInPolicy.expired(booking, cutoff));
    }

    @Test
    void lateArrivalCrossesMidnight() {
        String message = CheckInPolicy.notice(BookingStatus.CONFIRMED, day, LocalTime.of(23, 30),
                Instant.parse("2026-12-09T17:00:00Z"), true);
        assertTrue(message.contains("01:30 ngày 10/12/2026"));
    }

    @Test
    void sweepRechecksLockedStatusAndDoesNotRepeatCancellation() {
        BookingRepository repo = mock(BookingRepository.class);
        TransactionTemplate tx = mock(TransactionTemplate.class);
        doAnswer(call -> {
            Consumer<TransactionStatus> action = call.getArgument(0);
            action.accept(mock(TransactionStatus.class));
            return null;
        }).when(tx).executeWithoutResult(any());
        LocalDate yesterday = LocalDate.now(CheckInPolicy.ZONE).minusDays(2);
        Booking missed = Booking.builder().status(BookingStatus.CONFIRMED).checkInDate(yesterday).build();
        Booking arrived = Booking.builder().status(BookingStatus.CHECKED_IN).checkInDate(yesterday).build();
        when(repo.findArrivalCandidates(any())).thenReturn(List.of("a", "b"));
        when(repo.findByIdForUpdate("a")).thenReturn(Optional.of(missed));
        when(repo.findByIdForUpdate("b")).thenReturn(Optional.of(arrived));
        CheckInExpirationWorker worker = new CheckInExpirationWorker(repo, tx);
        worker.expire();
        Instant cancelled = missed.getCancelledAt();
        assertNotNull(cancelled);
        assertEquals(BookingStatus.NO_SHOW, missed.getStatus());
        assertEquals(CheckInPolicy.EXPIRED, missed.getCancelReason());
        assertEquals(BookingStatus.CHECKED_IN, arrived.getStatus());
        worker.expire();
        assertEquals(cancelled, missed.getCancelledAt());
        assertThrows(BusinessException.class, () -> CheckInPolicy.requireOpen(yesterday, null));
    }
}
