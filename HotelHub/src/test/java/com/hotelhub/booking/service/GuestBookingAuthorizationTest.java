package com.hotelhub.booking.service;

import com.hotelhub.billing.repository.PaymentRepository;
import com.hotelhub.billing.service.BillingService;
import com.hotelhub.billing.service.WalletService;
import com.hotelhub.booking.controller.BookingController;
import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.dto.request.BookingCancelRequest;
import com.hotelhub.booking.mapper.BookingMapper;
import com.hotelhub.booking.repository.BookingItemRepository;
import com.hotelhub.booking.repository.BookingRepository;
import com.hotelhub.booking.statemachine.BookingStateValidator;
import com.hotelhub.guest.domain.Guest;
import com.hotelhub.guest.repository.GuestRepository;
import com.hotelhub.guest.service.GuestService;
import com.hotelhub.housekeeping.service.HousekeepingService;
import com.hotelhub.property.controller.RoomCategoryController;
import com.hotelhub.property.dto.request.roomcategory.RoomCategoryCreateRequest;
import com.hotelhub.property.mapper.PropertyMapper;
import com.hotelhub.property.repository.RoomRepository;
import com.hotelhub.property.repository.RoomTypeRepository;
import com.hotelhub.property.service.RoomCategoryService;
import com.hotelhub.security.domain.CustomUserDetails;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class GuestBookingAuthorizationTest {

    @Configuration
    @EnableMethodSecurity
    static class SecurityTestConfig {
        @Bean BookingService bookingService() { return mock(BookingService.class); }
        @Bean BookingController bookingController(BookingService bookingService) { return new BookingController(bookingService); }
        @Bean RoomCategoryService roomCategoryService() { return mock(RoomCategoryService.class); }
        @Bean RoomCategoryController roomCategoryController(RoomCategoryService s) { return new RoomCategoryController(s); }
    }

    @Test
    void guestCanUseSelfServiceBookingEndpointsButCannotAccessStaffEndpoints() {
        try (var context = new AnnotationConfigApplicationContext(SecurityTestConfig.class)) {
            var bookingController = context.getBean(BookingController.class);
            var categoryController = context.getBean(RoomCategoryController.class);

            CustomUserDetails guestPrincipal = CustomUserDetails.builder()
                    .id("user-guest-1")
                    .username("guest1")
                    .authorities(List.of(new SimpleGrantedAuthority("ROLE_GUEST")))
                    .build();

            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(guestPrincipal, null, guestPrincipal.getAuthorities())
            );

            // Được phép gọi self-service /my
            assertDoesNotThrow(() -> bookingController.getMyBookings(guestPrincipal, null, PageRequest.of(0, 10)));
            assertDoesNotThrow(() -> bookingController.getMyBookingById(guestPrincipal, "bk-1"));

            // Bị chặn ở endpoint nội bộ Lễ tân / Quản trị
            assertThrows(AccessDeniedException.class, () -> bookingController.searchBookings(null, PageRequest.of(0, 10)));
            assertThrows(AccessDeniedException.class, () -> bookingController.suggestRoomsForBooking("bk-1"));
            assertThrows(AccessDeniedException.class, () -> categoryController.createRoomCategory(
                    new RoomCategoryCreateRequest("DLX", "Deluxe", null, 3, null, true)));
            assertThrows(AccessDeniedException.class, () -> categoryController.deleteRoomCategory("cat-1"));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void guestCannotReadOrCancelAnotherGuestsBooking() {
        BookingRepository bookingRepo = mock(BookingRepository.class);
        GuestRepository guestRepo = mock(GuestRepository.class);
        BookingServiceImpl service = new BookingServiceImpl(
                bookingRepo,
                mock(BookingItemRepository.class),
                guestRepo,
                mock(GuestService.class),
                mock(RoomTypeRepository.class),
                mock(RoomRepository.class),
                mock(BookingMapper.class),
                mock(PropertyMapper.class),
                new BookingStateValidator(),
                mock(BillingService.class),
                mock(WalletService.class),
                mock(PaymentRepository.class),
                new RoomAutoAssigner(),
                mock(RedissonClient.class),
                mock(KafkaTemplate.class),
                mock(HousekeepingService.class),
                mock(TransactionTemplate.class)
        );

        Guest guestA = Guest.builder().guestId("guest-A").userId("user-A").build();
        Booking bookingOfB = Booking.builder()
                .bookingId("bk-B")
                .guestId("guest-B")
                .status(BookingStatus.PENDING)
                .build();

        when(guestRepo.findByUserIdAndDeletedFalse("user-A")).thenReturn(Optional.of(guestA));
        when(bookingRepo.findByIdWithItems("bk-B")).thenReturn(Optional.of(bookingOfB));

        assertThrows(AccessDeniedException.class, () -> service.getMyBookingById("user-A", "bk-B"));
        BookingCancelRequest cancelReq = new BookingCancelRequest();
        cancelReq.setReason("Thay đổi kế hoạch");
        assertThrows(AccessDeniedException.class, () -> service.cancelMyBooking("user-A", "bk-B", cancelReq));
    }
}
