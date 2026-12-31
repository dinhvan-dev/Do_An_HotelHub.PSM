package com.hotelhub.booking.service;

import com.hotelhub.billing.enums.PaymentMethod;
import com.hotelhub.billing.enums.PaymentType;
import com.hotelhub.billing.repository.PaymentRepository;
import com.hotelhub.billing.service.BillingService;
import com.hotelhub.billing.service.WalletService;
import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.BookingItem;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.dto.request.BookingItemRequest;
import com.hotelhub.booking.dto.request.CheckInRequest;
import com.hotelhub.booking.dto.request.GuestBookingCreateRequest;
import com.hotelhub.booking.dto.response.AutoAssignSuggestionResponse;
import com.hotelhub.booking.dto.response.BookingDetailResponse;
import com.hotelhub.booking.dto.response.BookingItemResponse;
import com.hotelhub.booking.dto.response.RoomAvailabilityResponse;
import com.hotelhub.booking.exception.BookingErrorCode;
import com.hotelhub.booking.mapper.BookingMapper;
import com.hotelhub.booking.repository.BookingItemRepository;
import com.hotelhub.booking.repository.BookingRepository;
import com.hotelhub.booking.statemachine.BookingStateValidator;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.common.exception.CommonErrorCode;
import com.hotelhub.guest.domain.Guest;
import com.hotelhub.guest.domain.GuestStatus;
import com.hotelhub.guest.repository.GuestRepository;
import com.hotelhub.guest.service.GuestService;
import com.hotelhub.housekeeping.service.HousekeepingService;
import com.hotelhub.property.domain.LodgingKind;
import com.hotelhub.property.domain.ResortZone;
import com.hotelhub.property.domain.Room;
import com.hotelhub.property.domain.RoomCategory;
import com.hotelhub.property.domain.RoomStatus;
import com.hotelhub.property.domain.RoomType;
import com.hotelhub.property.domain.RoomViewType;
import com.hotelhub.property.dto.response.RoomResponse;
import com.hotelhub.property.mapper.PropertyMapper;
import com.hotelhub.property.repository.RoomRepository;
import com.hotelhub.property.repository.RoomTypeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BookingRoomSelectionTest {

    private BookingRepository bookingRepository;
    private BookingItemRepository bookingItemRepository;
    private GuestRepository guestRepository;
    private GuestService guestService;
    private RoomTypeRepository roomTypeRepository;
    private RoomRepository roomRepository;
    private BookingMapper bookingMapper;
    private PropertyMapper propertyMapper;
    private BillingService billingService;
    private WalletService walletService;
    private PaymentRepository paymentRepository;
    private RedissonClient redissonClient;
    private TransactionTemplate transactionTemplate;
    private BookingServiceImpl service;

    @BeforeEach
    void setUp() throws Exception {
        bookingRepository = mock(BookingRepository.class);
        bookingItemRepository = mock(BookingItemRepository.class);
        guestRepository = mock(GuestRepository.class);
        guestService = mock(GuestService.class);
        roomTypeRepository = mock(RoomTypeRepository.class);
        roomRepository = mock(RoomRepository.class);
        bookingMapper = mock(BookingMapper.class);
        propertyMapper = mock(PropertyMapper.class);
        billingService = mock(BillingService.class);
        walletService = mock(WalletService.class);
        paymentRepository = mock(PaymentRepository.class);
        redissonClient = mock(RedissonClient.class);
        transactionTemplate = mock(TransactionTemplate.class);

        when(transactionTemplate.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> cb = inv.getArgument(0);
            return cb.doInTransaction(null);
        });

        RLock mockLock = mock(RLock.class);
        when(mockLock.tryLock(anyLong(), anyLong(), any(TimeUnit.class))).thenReturn(true);
        when(mockLock.isHeldByCurrentThread()).thenReturn(true);
        when(redissonClient.getLock(anyString())).thenReturn(mockLock);
        when(redissonClient.getMultiLock(any(RLock[].class))).thenReturn(mockLock);

        RAtomicLong seq = mock(RAtomicLong.class);
        when(seq.incrementAndGet()).thenReturn(1L);
        when(redissonClient.getAtomicLong(anyString())).thenReturn(seq);

        service = new BookingServiceImpl(
                bookingRepository,
                bookingItemRepository,
                guestRepository,
                guestService,
                roomTypeRepository,
                roomRepository,
                bookingMapper,
                propertyMapper,
                new BookingStateValidator(),
                billingService,
                walletService,
                paymentRepository,
                new RoomAutoAssigner(),
                redissonClient,
                mock(KafkaTemplate.class),
                mock(HousekeepingService.class),
                transactionTemplate,
                null
        );
    }

    @Test
    void checkInRejectsAnInactiveCleanRoom() {
        Room room = Room.builder().roomId("inactive").roomType(sampleRoomType()).active(false).build();
        Booking booking = Booking.builder().bookingId("b").status(BookingStatus.CONFIRMED)
                .checkInDate(LocalDate.now().plusDays(1)).checkOutDate(LocalDate.now().plusDays(2)).build();
        booking.addItem(BookingItem.builder().bookingItemId("item").roomTypeId("rt-std").build());
        when(bookingRepository.findByIdWithItems("b")).thenReturn(Optional.of(booking));
        when(bookingRepository.findByIdForUpdate("b")).thenReturn(Optional.of(booking));
        when(roomRepository.findByIdForUpdate("inactive")).thenReturn(Optional.of(room));
        CheckInRequest request = CheckInRequest.builder()
                .roomAssignments(List.of(new CheckInRequest.RoomAssignment("item", "inactive"))).build();

        var failure = assertThrows(BusinessException.class, () -> service.checkIn("b", request));
        assertEquals(BookingErrorCode.ROOM_NOT_AVAILABLE, failure.getErrorCode());
        verify(roomRepository, never()).save(any());
    }

    private RoomType sampleRoomType() {
        RoomCategory cat = RoomCategory.builder().categoryId("cat-std").code("STD").name("Standard").tierLevel(1).active(true).build();
        return RoomType.builder()
                .roomTypeId("rt-std")
                .code("RT_STD")
                .name("Standard Nature Room")
                .roomCategory(cat)
                .viewType(RoomViewType.GARDEN)
                .basePrice(BigDecimal.valueOf(500_000))
                .maxOccupancy(2)
                .coverImageUrl("/uploads/rooms/rt-std.jpg")
                .active(true)
                .build();
    }

    @Test
    void checkAvailabilityIncludesPhysicalRoomsWithConflictFlags() {
        RoomType rt = sampleRoomType();
        Room r101 = Room.builder().roomId("room-101").roomNumber("101").floor(1).roomType(rt).status(RoomStatus.VACANT_CLEAN).active(true).build();
        Room r102 = Room.builder().roomId("room-102").roomNumber("102").floor(1).roomType(rt).viewType(RoomViewType.MOUNTAIN).coverImageUrl("/uploads/rooms/102.jpg").status(RoomStatus.VACANT_CLEAN).active(true).build();
        ResortZone main = new ResortZone();
        main.setName("Tòa chính");
        r102.setResortZone(main);

        LocalDate checkIn = LocalDate.now().plusDays(3);
        LocalDate checkOut = LocalDate.now().plusDays(5);

        when(roomTypeRepository.findAllByActiveTrueAndDeletedFalse()).thenReturn(List.of(rt));
        when(roomRepository.findActiveRoomsByRoomTypeIdsAndStatusNot(List.of("rt-std"), RoomStatus.MAINTENANCE))
                .thenReturn(List.of(r101, r102));
        when(bookingItemRepository.findConflictingRoomIds(eq(List.of("room-101", "room-102")), any(), eq(checkIn), eq(checkOut)))
                .thenReturn(List.of("room-101"));
        when(bookingItemRepository.countBookedRoomsByRoomTypeAndDateRange(eq("rt-std"), any(), eq(checkIn), eq(checkOut)))
                .thenReturn(1L);

        List<RoomAvailabilityResponse> result = service.checkAvailability(checkIn, checkOut, null);

        assertEquals(1, result.size());
        RoomAvailabilityResponse resp = result.get(0);
        assertEquals(2, resp.getTotalRoomsCount());
        assertEquals(1, resp.getAvailableRoomsCount());
        assertEquals(2, resp.getAvailableRooms().size());

        assertFalse(resp.getAvailableRooms().get(0).isAvailable());
        assertEquals("101", resp.getAvailableRooms().get(0).getRoomNumber());
        assertEquals(RoomViewType.GARDEN, resp.getAvailableRooms().get(0).getViewType());

        assertTrue(resp.getAvailableRooms().get(1).isAvailable());
        assertEquals("102", resp.getAvailableRooms().get(1).getRoomNumber());
        assertEquals(RoomViewType.MOUNTAIN, resp.getAvailableRooms().get(1).getViewType());
        assertTrue(resp.getAvailableRooms().get(1).isHasCustomImages());
        assertEquals("Tòa chính", resp.getAvailableRooms().get(1).getZoneName());
    }

    @ParameterizedTest
    @EnumSource(LodgingKind.class)
    void bookingOnePhysicalUnitLocksBothKeysAndChargesForOneUnit(LodgingKind lodgingKind) {
        RoomType rt = sampleRoomType();
        rt.setLodgingKind(lodgingKind);
        rt.setBedroomCount(lodgingKind == LodgingKind.ROOM ? 1 : 2);
        String unitNumber = switch (lodgingKind) {
            case ROOM -> "104";
            case VILLA -> "V-01";
            case BUNGALOW -> "B-03";
        };
        Integer floor = lodgingKind == LodgingKind.ROOM ? 1 : null;
        Room r104 = Room.builder()
                .roomId("room-104")
                .roomNumber(unitNumber)
                .floor(floor)
                .roomType(rt)
                .viewType(RoomViewType.GARDEN)
                .status(RoomStatus.VACANT_CLEAN)
                .active(true)
                .build();

        Guest guest = Guest.builder().guestId("guest-1").userId("user-1").fullName("Nguyen Van A").phoneNumber("0901234567").status(GuestStatus.ACTIVE).build();
        when(guestService.resolveOrCreateGuestForUser(any(), any(), any(), any(), any(), any())).thenReturn(guest);
        when(guestRepository.findByIdAndDeletedFalse("guest-1")).thenReturn(Optional.of(guest));
        when(bookingRepository.countByGuestIdAndStatusInAndDeletedFalse(eq("guest-1"), any())).thenReturn(0L);
        when(roomRepository.countByRoomTypeIdAndStatusNotAndActiveTrueAndDeletedFalse("rt-std", RoomStatus.MAINTENANCE)).thenReturn(4L);
        when(bookingItemRepository.countBookedRoomsByRoomTypeAndDateRange(eq("rt-std"), any(), any(), any())).thenReturn(1L);
        when(roomTypeRepository.findForBookingById("rt-std")).thenReturn(Optional.of(rt));
        when(roomRepository.findByIdForUpdate("room-104")).thenReturn(Optional.of(r104));
        when(bookingItemRepository.existsConflictingRoomAssignment(eq("room-104"), isNull(), any(), any(), any())).thenReturn(false);

        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            b.setBookingId("bk-104");
            b.getItems().forEach(i -> i.setBookingItemId("bi-104"));
            return b;
        });
        when(bookingMapper.toDetailResponse(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            List<BookingItemResponse> itemResps = b.getItems().stream()
                    .map(i -> BookingItemResponse.builder()
                            .bookingItemId(i.getId())
                            .id(i.getId())
                            .roomTypeId(i.getRoomTypeId())
                            .roomId(i.getRoomId())
                            .adults(i.getAdults())
                            .children(i.getChildren())
                            .nightlyRate(i.getNightlyRate())
                            .subtotal(i.getSubtotal())
                            .build())
                    .toList();
            return BookingDetailResponse.builder()
                    .bookingId(b.getId())
                    .id(b.getId())
                    .bookingCode(b.getBookingCode())
                    .status(b.getStatus())
                    .items(itemResps)
                    .build();
        });
        when(roomTypeRepository.findAllById(any())).thenReturn(List.of(rt));
        when(roomRepository.findAllById(any())).thenReturn(List.of(r104));
        when(paymentRepository.sumNetPaidAmountByBookingId("bk-104")).thenReturn(BigDecimal.ZERO);

        GuestBookingCreateRequest req = GuestBookingCreateRequest.builder()
                .checkInDate(LocalDate.now().plusDays(3))
                .checkOutDate(LocalDate.now().plusDays(5))
                .expectedCheckInTime(LocalTime.of(16, 30))
                .expectedCheckOutTime(LocalTime.of(10, 15))
                .fullName("Nguyen Van A")
                .phoneNumber("0901234567")
                .payDepositOnline(false)
                .items(List.of(BookingItemRequest.builder()
                        .roomTypeId("rt-std")
                        .roomId("room-104")
                        .adults(2)
                        .children(0)
                        .quantity(1)
                        .build()))
                .build();

        BookingDetailResponse detail = service.createGuestBooking("user-1", req);

        verify(redissonClient).getLock("lock:roomtype:rt-std");
        verify(redissonClient).getLock("lock:room:room-104");

        ArgumentCaptor<Booking> savedCaptor = ArgumentCaptor.forClass(Booking.class);
        verify(bookingRepository).save(savedCaptor.capture());
        assertEquals(LocalTime.of(16, 30), savedCaptor.getValue().getExpectedCheckInTime());
        assertEquals(LocalTime.of(10, 15), savedCaptor.getValue().getExpectedCheckOutTime());
        assertEquals(1, savedCaptor.getValue().getItems().size());
        assertEquals("room-104", savedCaptor.getValue().getItems().get(0).getRoomId());
        assertEquals(0, rt.getBasePrice().multiply(BigDecimal.valueOf(2))
                .compareTo(savedCaptor.getValue().getTotalAmount()));

        assertEquals(unitNumber, detail.getRoomNumber());
        assertEquals(unitNumber, detail.getItems().get(0).getRoomNumber());
        assertEquals(floor, detail.getItems().get(0).getRoomFloor());
        assertEquals(RoomViewType.GARDEN, detail.getItems().get(0).getRoomViewType());
    }

    @Test
    void createGuestBookingRejectsConflictingPhysicalRoom() {
        RoomType rt = sampleRoomType();
        Room r104 = Room.builder().roomId("room-104").roomNumber("104").floor(1).roomType(rt).status(RoomStatus.VACANT_CLEAN).active(true).build();
        Guest guest = Guest.builder().guestId("guest-1").userId("user-1").status(GuestStatus.ACTIVE).build();

        when(guestService.resolveOrCreateGuestForUser(any(), any(), any(), any(), any(), any())).thenReturn(guest);
        when(guestRepository.findByIdAndDeletedFalse("guest-1")).thenReturn(Optional.of(guest));
        when(bookingRepository.countByGuestIdAndStatusInAndDeletedFalse(eq("guest-1"), any())).thenReturn(0L);
        when(roomRepository.countByRoomTypeIdAndStatusNotAndActiveTrueAndDeletedFalse("rt-std", RoomStatus.MAINTENANCE)).thenReturn(4L);
        when(bookingItemRepository.countBookedRoomsByRoomTypeAndDateRange(eq("rt-std"), any(), any(), any())).thenReturn(1L);
        when(roomTypeRepository.findForBookingById("rt-std")).thenReturn(Optional.of(rt));
        when(roomRepository.findByIdForUpdate("room-104")).thenReturn(Optional.of(r104));
        when(bookingItemRepository.existsConflictingRoomAssignment(eq("room-104"), isNull(), any(), any(), any())).thenReturn(true);

        GuestBookingCreateRequest req = GuestBookingCreateRequest.builder()
                .checkInDate(LocalDate.now().plusDays(3))
                .checkOutDate(LocalDate.now().plusDays(5))
                .fullName("Nguyen Van A")
                .phoneNumber("0901234567")
                .payDepositOnline(false)
                .items(List.of(BookingItemRequest.builder().roomTypeId("rt-std").roomId("room-104").adults(2).quantity(1).build()))
                .build();

        BusinessException ex = assertThrows(BusinessException.class, () -> service.createGuestBooking("user-1", req));
        assertEquals(BookingErrorCode.ROOM_NOT_AVAILABLE, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("104"));
    }

    @Test
    void createGuestBookingRejectsDuplicateRoomIdInSameRequest() {
        RoomType rt = sampleRoomType();
        Room r104 = Room.builder().roomId("room-104").roomNumber("104").floor(1).roomType(rt).status(RoomStatus.VACANT_CLEAN).active(true).build();
        Guest guest = Guest.builder().guestId("guest-1").userId("user-1").status(GuestStatus.ACTIVE).build();

        when(guestService.resolveOrCreateGuestForUser(any(), any(), any(), any(), any(), any())).thenReturn(guest);
        when(guestRepository.findByIdAndDeletedFalse("guest-1")).thenReturn(Optional.of(guest));
        when(bookingRepository.countByGuestIdAndStatusInAndDeletedFalse(eq("guest-1"), any())).thenReturn(0L);
        when(roomRepository.countByRoomTypeIdAndStatusNotAndActiveTrueAndDeletedFalse("rt-std", RoomStatus.MAINTENANCE)).thenReturn(4L);
        when(bookingItemRepository.countBookedRoomsByRoomTypeAndDateRange(eq("rt-std"), any(), any(), any())).thenReturn(0L);
        when(roomTypeRepository.findForBookingById("rt-std")).thenReturn(Optional.of(rt));
        when(roomRepository.findByIdForUpdate("room-104")).thenReturn(Optional.of(r104));
        when(bookingItemRepository.existsConflictingRoomAssignment(eq("room-104"), isNull(), any(), any(), any())).thenReturn(false);

        GuestBookingCreateRequest req = GuestBookingCreateRequest.builder()
                .checkInDate(LocalDate.now().plusDays(3))
                .checkOutDate(LocalDate.now().plusDays(5))
                .fullName("Nguyen Van A")
                .phoneNumber("0901234567")
                .payDepositOnline(false)
                .items(List.of(
                        BookingItemRequest.builder().roomTypeId("rt-std").roomId("room-104").adults(2).quantity(1).build(),
                        BookingItemRequest.builder().roomTypeId("rt-std").roomId("room-104").adults(2).quantity(1).build()
                ))
                .build();

        BusinessException ex = assertThrows(BusinessException.class, () -> service.createGuestBooking("user-1", req));
        assertEquals(CommonErrorCode.INVALID_REQUEST, ex.getErrorCode());
    }

    @Test
    void suggestRoomsForBookingPreservesGuestPreSelectedRoomWithoutSelfConflict() {
        RoomType rt = sampleRoomType();
        Room r104 = Room.builder().roomId("room-104").roomNumber("104").floor(1).roomType(rt).status(RoomStatus.VACANT_CLEAN).active(true).build();
        Room r101 = Room.builder().roomId("room-101").roomNumber("101").floor(1).roomType(rt).status(RoomStatus.VACANT_CLEAN).active(true).build();

        BookingItem item = BookingItem.builder()
                .bookingItemId("bi-1")
                .roomTypeId("rt-std")
                .roomId("room-104")
                .adults(2)
                .children(0)
                .build();
        Booking booking = Booking.builder()
                .bookingId("bk-pre")
                .bookingCode("BK-20261210-0001")
                .status(BookingStatus.CONFIRMED)
                .checkInDate(LocalDate.now().plusDays(3))
                .checkOutDate(LocalDate.now().plusDays(5))
                .items(List.of(item))
                .build();

        when(bookingRepository.findByIdWithItems("bk-pre")).thenReturn(Optional.of(booking));
        when(roomTypeRepository.findAllByRoomTypeIdInAndDeletedFalse(any())).thenReturn(List.of(rt));
        when(roomRepository.findByRoomTypeIdAndStatusAndActiveTrueAndDeletedFalse("rt-std", RoomStatus.VACANT_CLEAN))
                .thenReturn(List.of(r101, r104));
        when(bookingItemRepository.findConflictingRoomIdsExcludingBooking(
                eq(List.of("room-101", "room-104")), eq("bk-pre"), any(), any(), any()))
                .thenReturn(List.of());
        when(roomRepository.findAllById(any())).thenReturn(List.of(r104));
        RoomResponse dto101 = new RoomResponse(
                "room-101", "room-101", "101", 1, RoomStatus.VACANT_CLEAN, null, true,
                null, RoomViewType.GARDEN, RoomViewType.GARDEN,
                null, List.of(), null, null, List.of(),
                "rt-std", "Standard Nature Room", "RT_STD", "cat-std", "Standard", BigDecimal.valueOf(500_000),
                null, null, null, null, null, null
        );
        RoomResponse dto104 = new RoomResponse(
                "room-104", "room-104", "104", 1, RoomStatus.VACANT_CLEAN, null, true,
                RoomViewType.GARDEN, RoomViewType.GARDEN, RoomViewType.GARDEN,
                null, List.of(), null, null, List.of(),
                "rt-std", "Standard Nature Room", "RT_STD", "cat-std", "Standard", BigDecimal.valueOf(500_000),
                null, null, null, null, null, null
        );
        when(propertyMapper.toResponse(r104)).thenReturn(dto104);
        when(propertyMapper.toRoomResponseList(any())).thenReturn(List.of(dto101, dto104));

        AutoAssignSuggestionResponse suggestion = service.suggestRoomsForBooking("bk-pre");

        assertTrue(suggestion.isAllItemsAssignable());
        assertEquals(1, suggestion.getItemSuggestions().size());
        var itemSug = suggestion.getItemSuggestions().get(0);
        assertEquals("room-104", itemSug.getCurrentAssignedRoomId());
        assertEquals("104", itemSug.getCurrentAssignedRoomNumber());
        assertNotNull(itemSug.getSuggestedRoom());
        assertEquals("room-104", itemSug.getSuggestedRoom().id());
        assertTrue(itemSug.getCandidateRooms().stream().anyMatch(c -> "room-104".equals(c.id())));
        assertTrue(itemSug.getMatchReasons().stream().anyMatch(r -> r.contains("104")));
    }

    @Test
    void createGuestBookingWithWalletDebitsBeforeBillingInitAndConfirmsBooking() {
        RoomType rt = sampleRoomType();
        Room r104 = Room.builder()
                .roomId("room-104")
                .roomNumber("104")
                .floor(1)
                .roomType(rt)
                .viewType(RoomViewType.GARDEN)
                .status(RoomStatus.VACANT_CLEAN)
                .active(true)
                .build();

        Guest guest = Guest.builder().guestId("guest-1").userId("user-1").fullName("Nguyen Van A").phoneNumber("0901234567").status(GuestStatus.ACTIVE).build();
        when(guestService.resolveOrCreateGuestForUser(any(), any(), any(), any(), any(), any())).thenReturn(guest);
        when(guestRepository.findByIdAndDeletedFalse("guest-1")).thenReturn(Optional.of(guest));
        when(bookingRepository.countByGuestIdAndStatusInAndDeletedFalse(eq("guest-1"), any())).thenReturn(0L);
        when(roomRepository.countByRoomTypeIdAndStatusNotAndActiveTrueAndDeletedFalse("rt-std", RoomStatus.MAINTENANCE)).thenReturn(4L);
        when(bookingItemRepository.countBookedRoomsByRoomTypeAndDateRange(eq("rt-std"), any(), any(), any())).thenReturn(0L);
        when(roomTypeRepository.findForBookingById("rt-std")).thenReturn(Optional.of(rt));
        when(roomRepository.findByIdForUpdate("room-104")).thenReturn(Optional.of(r104));
        when(bookingItemRepository.existsConflictingRoomAssignment(eq("room-104"), isNull(), any(), any(), any())).thenReturn(false);

        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            b.setBookingId("bk-wal-1");
            b.getItems().forEach(i -> i.setBookingItemId("bi-wal-1"));
            return b;
        });
        when(bookingMapper.toDetailResponse(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            return BookingDetailResponse.builder()
                    .bookingId(b.getId())
                    .bookingCode(b.getBookingCode())
                    .status(b.getStatus())
                    .totalAmount(b.getTotalAmount())
                    .depositAmount(b.getDepositAmount())
                    .items(List.of())
                    .build();
        });
        when(roomTypeRepository.findAllById(any())).thenReturn(List.of(rt));
        when(roomRepository.findAllById(any())).thenReturn(List.of(r104));
        when(paymentRepository.sumNetPaidAmountByBookingId("bk-wal-1")).thenReturn(BigDecimal.valueOf(1_000_000));

        GuestBookingCreateRequest req = GuestBookingCreateRequest.builder()
                .checkInDate(LocalDate.now().plusDays(3))
                .checkOutDate(LocalDate.now().plusDays(5)) // 2 đêm x 500k = 1,000,000
                .fullName("Nguyen Van A")
                .phoneNumber("0901234567")
                .paymentMethod(PaymentMethod.WALLET)
                .payFullAmount(true)
                .items(List.of(BookingItemRequest.builder()
                        .roomTypeId("rt-std")
                        .roomId("room-104")
                        .adults(2)
                        .children(0)
                        .quantity(1)
                        .build()))
                .build();

        BookingDetailResponse detail = service.createGuestBooking("user-1", req);

        assertEquals(BookingStatus.CONFIRMED, detail.getStatus());
        var order = inOrder(walletService, billingService);
        order.verify(walletService).debitForBooking(
                eq("guest-1"),
                eq("bk-wal-1"),
                anyString(),
                argThat(a -> a.compareTo(BigDecimal.valueOf(1_000_000)) == 0),
                eq(PaymentType.FULL_PAYMENT),
                anyString()
        );
        order.verify(billingService).initializeBookingBilling(any(Booking.class));
    }
}
