package com.hotelhub.booking.service;

import com.hotelhub.booking.domain.*;
import com.hotelhub.booking.repository.BookingRepository;
import com.hotelhub.guest.domain.Guest;
import com.hotelhub.guest.repository.GuestRepository;
import com.hotelhub.property.domain.Room;
import com.hotelhub.property.repository.RoomRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BookingNoticeTest {
    @Mock GuestRepository guests;
    @Mock BookingRepository bookings;
    @Mock RoomRepository rooms;
    @InjectMocks BookingServiceImpl service;

    @Test void eachNoticeLinksToItsOwnBookingAndRooms() {
        when(guests.findByUserIdAndDeletedFalse("user")).thenReturn(Optional.of(Guest.builder().guestId("guest").build()));
        Booking cancelled = Booking.builder().bookingId("a").bookingCode("BK-A").status(BookingStatus.CANCELLED)
                .items(List.of(BookingItem.builder().roomId("1").build(), BookingItem.builder().roomId("2").build())).build();
        Booking upcoming = Booking.builder().bookingId("b").bookingCode("BK-B").status(BookingStatus.CONFIRMED)
                .checkInDate(LocalDate.now().plusDays(4)).build();
        upcoming.setCreatedAt(Instant.now());
        when(bookings.findGuestNotices(eq("guest"), any(), any())).thenReturn(List.of(cancelled, upcoming));
        when(rooms.findAllById(Set.of("1", "2"))).thenReturn(List.of(
                Room.builder().roomId("1").roomNumber("1104").build(),
                Room.builder().roomId("2").roomNumber("1105").build()));
        var notices = service.getCheckInNotices("user");
        assertEquals(2, notices.size());
        assertEquals("a", notices.getFirst().bookingId());
        assertEquals("1104, 1105", notices.getFirst().roomNumber());
        assertTrue(notices.getFirst().message().contains("hủy"));
        assertEquals("b", notices.getLast().bookingId());
        assertEquals("", notices.getLast().roomNumber());
        assertTrue(notices.getLast().message().contains("thành công"));
    }
}
