package com.hotelhub.booking.service;

import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.domain.CheckInPolicy;
import com.hotelhub.booking.repository.BookingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDate;

@Component
@ConditionalOnProperty(name = "hotelhub.check-in.expiration-enabled", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class CheckInExpirationWorker {
    private final BookingRepository bookings;
    private final TransactionTemplate transactions;

    @Scheduled(fixedDelay = 60000)
    public void expire() {
        for (String id : bookings.findArrivalCandidates(LocalDate.now(CheckInPolicy.ZONE))) {
            try {
                transactions.executeWithoutResult(tx -> bookings.findByIdForUpdate(id).ifPresent(booking -> {
                    Instant now = Instant.now();
                    if (booking.getStatus() != BookingStatus.CONFIRMED || !CheckInPolicy.expired(booking, now)) return;
                    booking.setStatus(BookingStatus.NO_SHOW);
                    booking.setCancelledAt(now);
                    booking.setCancelReason(CheckInPolicy.EXPIRED);
                }));
            } catch (RuntimeException failure) {
                log.error("Không thể xử lý hạn nhận phòng của đơn {}", id, failure);
            }
        }
    }
}
