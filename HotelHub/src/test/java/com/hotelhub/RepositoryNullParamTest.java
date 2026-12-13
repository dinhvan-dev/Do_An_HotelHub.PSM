package com.hotelhub;

import com.hotelhub.billing.domain.Payment;
import com.hotelhub.billing.enums.PaymentMethod;
import com.hotelhub.billing.enums.PaymentStatus;
import com.hotelhub.billing.enums.PaymentType;
import com.hotelhub.billing.repository.PaymentRepository;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.repository.BookingItemRepository;
import com.hotelhub.booking.repository.BookingRepository;
import com.hotelhub.guest.repository.GuestRepository;
import com.hotelhub.property.repository.RoomRepository;
import com.hotelhub.property.repository.RoomTypeRepository;
import com.hotelhub.security.domain.Role;
import com.hotelhub.security.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

@SpringBootTest
@Transactional
class RepositoryNullParamTest {

    @Autowired BookingRepository bookingRepository;
    @Autowired BookingItemRepository bookingItemRepository;
    @Autowired GuestRepository guestRepository;
    @Autowired RoomRepository roomRepository;
    @Autowired RoomTypeRepository roomTypeRepository;
    @Autowired PaymentRepository paymentRepository;
    @Autowired UserRepository userRepository;

    @Test
    void allSearchQueriesHandleNullParametersOnPostgres() {
        var page = PageRequest.of(0, 1);
        LocalDate today = LocalDate.now();

        assertDoesNotThrow(() -> bookingRepository.searchBookings(null, null, null, null, page), "bookingRepository.searchBookings(all null)");
        assertDoesNotThrow(() -> bookingRepository.searchBookings("", null, null, null, page), "bookingRepository.searchBookings(empty keyword)");
        assertDoesNotThrow(() -> bookingRepository.searchBookings(null, BookingStatus.CONFIRMED, today.minusDays(30), null, page), "bookingRepository.searchBookings(from only)");
        assertDoesNotThrow(() -> bookingRepository.searchBookings(null, null, null, today.plusDays(30), page), "bookingRepository.searchBookings(to only)");
        assertDoesNotThrow(() -> bookingRepository.searchBookings("BK", BookingStatus.CONFIRMED, today.minusDays(30), today.plusDays(30), page), "bookingRepository.searchBookings(non-null)");
        assertDoesNotThrow(() -> bookingRepository.findMyBookings("non-existent-guest", null, page), "bookingRepository.findMyBookings(status null)");
        assertDoesNotThrow(() -> bookingItemRepository.existsConflictingRoomAssignment("r1", null, List.of(BookingStatus.CONFIRMED), today, today.plusDays(1)), "existsConflictingRoomAssignment(exclude null)");
        assertDoesNotThrow(() -> bookingItemRepository.findConflictingRoomIdsExcludingBooking(List.of("r1"), null, List.of(BookingStatus.CONFIRMED), today, today.plusDays(1)), "findConflictingRoomIdsExcludingBooking(exclude null)");
        assertDoesNotThrow(() -> guestRepository.searchGuests(null, null, null, null, page), "guestRepository.searchGuests(all null)");
        assertDoesNotThrow(() -> roomRepository.searchRooms(null, null, null, page), "roomRepository.searchRooms(all null)");
        assertDoesNotThrow(() -> roomRepository.findRoomsForFloorPlan(null, null, null), "roomRepository.findRoomsForFloorPlan(all null)");
        assertDoesNotThrow(() -> roomTypeRepository.findActiveByCategory(null), "roomTypeRepository.findActiveByCategory(null)");
        assertDoesNotThrow(() -> roomTypeRepository.findAvailableRoomTypes(null, 1, 0, null, null), "roomTypeRepository.findAvailableRoomTypes(nulls)");
        assertDoesNotThrow(() -> paymentRepository.findShiftPayments(Instant.now().minusSeconds(3600), Instant.now(), null), "paymentRepository.findShiftPayments(staff null)");
        assertDoesNotThrow(() -> userRepository.searchStaff(Set.of(Role.ADMIN, Role.MANAGER), null, null, page), "userRepository.searchStaff(nulls)");
    }

    @Test
    void noticesOnlyReturnBookingsOfTheRequestedGuest() {
        var notices = bookingRepository.findGuestNotices("missing-guest", LocalDate.now().plusDays(1),
                Instant.now().minusSeconds(604800));
        org.junit.jupiter.api.Assertions.assertTrue(notices.isEmpty());
    }

    @Test
    void paymentsTableAcceptsWalletAndFullPaymentOnPostgres() {
        Payment walletFull = Payment.builder()
                .bookingId("bk-check-constraint-test")
                .paymentCode("WAL-TEST-CHK1")
                .amount(BigDecimal.valueOf(500_000))
                .paymentMethod(PaymentMethod.WALLET)
                .paymentType(PaymentType.FULL_PAYMENT)
                .paymentStatus(PaymentStatus.COMPLETED)
                .note("Verify PostgreSQL CHECK constraints for WALLET & FULL_PAYMENT")
                .build();

        assertDoesNotThrow(() -> paymentRepository.saveAndFlush(walletFull));
    }
}
