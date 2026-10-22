package com.hotelhub.booking.service;

import com.hotelhub.billing.service.BillingService;
import com.hotelhub.billing.service.BillingServiceImpl;
import com.hotelhub.booking.config.BookingKafkaConfig;
import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.BookingItem;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.dto.request.*;
import com.hotelhub.booking.dto.response.BookingDetailResponse;
import com.hotelhub.booking.dto.response.BookingResponse;
import com.hotelhub.booking.dto.response.RoomAvailabilityResponse;
import com.hotelhub.booking.event.BookingCheckedInEvent;
import com.hotelhub.booking.event.BookingCreatedEvent;
import com.hotelhub.booking.exception.BookingErrorCode;
import com.hotelhub.booking.mapper.BookingMapper;
import com.hotelhub.booking.repository.BookingItemRepository;
import com.hotelhub.booking.repository.BookingRepository;
import com.hotelhub.booking.statemachine.BookingStateValidator;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.common.response.PageResponse;
import com.hotelhub.guest.domain.Guest;
import com.hotelhub.guest.domain.GuestStatus;
import com.hotelhub.guest.exception.GuestErrorCode;
import com.hotelhub.guest.repository.GuestRepository;
import com.hotelhub.guest.service.GuestService;
import com.hotelhub.housekeeping.service.HousekeepingService;
import com.hotelhub.property.domain.Room;
import com.hotelhub.property.domain.RoomStatus;
import com.hotelhub.property.domain.RoomType;
import com.hotelhub.property.exception.PropertyErrorCode;
import com.hotelhub.property.repository.RoomRepository;
import com.hotelhub.property.repository.RoomTypeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.RedissonMultiLock;
import org.redisson.api.RBlockingQueue;
import org.redisson.api.RDelayedQueue;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class BookingServiceImpl implements BookingService {

    private final BookingRepository bookingRepository;
    private final BookingItemRepository bookingItemRepository;
    private final GuestRepository guestRepository;
    private final GuestService guestService;
    private final RoomTypeRepository roomTypeRepository;
    private final RoomRepository roomRepository;
    private final BookingMapper bookingMapper;
    private final BookingStateValidator stateValidator;
    private final BillingServiceImpl billingServiceImpl;
    private final RedissonClient redissonClient;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final HousekeepingService housekeepingService;

    private static final List<BookingStatus> HOLD_STATUSES = List.of(
            BookingStatus.PENDING, BookingStatus.CONFIRMED, BookingStatus.CHECKED_IN
    );

    // =========================================================================
    // 1. TẠO MỚI ĐƠN ĐẶT PHÒNG (KHÓA NGOÀI TRANSACTION ĐỂ ĐẢM BẢO AN TOÀN TUYỆT ĐỐI)
    // =========================================================================

    @Override
    public BookingDetailResponse createBooking(BookingCreateRequest request) {
        log.info("[BookingService] Bắt đầu quy trình tạo đơn đặt phòng cho khách ID: {}", request.getGuestId());

        // Thu thập các RoomType cần khóa
        Set<String> roomTypeIds = request.getItems().stream()
                .map(BookingItemRequest::getRoomTypeId)
                .collect(Collectors.toSet());

        // Tạo danh sách Lock được sắp xếp theo ID để chống Deadlock
        List<RLock> lockList = roomTypeIds.stream()
                .sorted()
                .map(id -> redissonClient.getLock(String.format("lock:roomtype:%s", id)))
                .toList();

        // Sử dụng RedissonMultiLock để đảm bảo tính nguyên tử (Không bao giờ rò rỉ khóa)
        RedissonMultiLock multiLock = new RedissonMultiLock(lockList.toArray(new RLock[0]));

        try {
            boolean acquired = multiLock.tryLock(5, 15, TimeUnit.SECONDS);
            if (!acquired) {
                log.warn("[BookingService] Không thể lấy khóa phân tán cho các loại phòng!");
                throw new BusinessException(BookingErrorCode.BOOKING_CONCURRENT_LOCK_FAILED);
            }

            // Gọi hàm thực thi Transaction bên trong.
            // KHÓA CHỈ ĐƯỢC GIẢI PHÓNG SAU KHI TRANSACTION NÀY ĐÃ HOÀN TẤT COMMIT VÀO DB!
            return executeCreateBookingInsideTransaction(request);

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(BookingErrorCode.BOOKING_CONCURRENT_LOCK_FAILED);
        } finally {
            if (multiLock.isHeldByCurrentThread()) {
                multiLock.unlock(); // Giải phóng an toàn sau khi DB đã commit 100%
            }
        }
    }

    /**
     * Tầng giao dịch DB độc lập: Đảm bảo commit xong xuôi thì Tầng ngoài mới nhả Lock!
     */
    @Transactional
    public BookingDetailResponse executeCreateBookingInsideTransaction(BookingCreateRequest request) {
        Guest guest = guestRepository.findByIdAndDeletedFalse(request.getGuestId())
                .orElseThrow(() -> new BusinessException(GuestErrorCode.GUEST_NOT_FOUND));

        if (guest.getStatus() == GuestStatus.BLACKLISTED) {
            throw new BusinessException(GuestErrorCode.GUEST_IS_BLACKLISTED);
        }

        long nights = ChronoUnit.DAYS.between(request.getCheckInDate(), request.getCheckOutDate());
        if (nights <= 0) {
            throw new BusinessException(BookingErrorCode.INVALID_BOOKING_DATES);
        }

        // Kiểm tra số lượng phòng trống của từng loại
        Map<String, Long> roomTypeCounts = request.getItems().stream()
                .collect(Collectors.groupingBy(BookingItemRequest::getRoomTypeId, Collectors.counting()));

        for (Map.Entry<String, Long> entry : roomTypeCounts.entrySet()) {
            String roomTypeId = entry.getKey();
            long requiredCount = entry.getValue();

            long totalPhysical = roomRepository.countByRoomTypeIdAndActiveTrueAndDeletedFalse(roomTypeId);
            long currentlyBooked = bookingItemRepository.countBookedRoomsByRoomTypeAndDateRange(
                    roomTypeId, HOLD_STATUSES, request.getCheckInDate(), request.getCheckOutDate());

            long available = totalPhysical - currentlyBooked;
            if (available < requiredCount) {
                throw new BusinessException(BookingErrorCode.ROOM_NOT_AVAILABLE);
            }
        }

        Booking booking = new Booking();
        booking.setBookingCode(generateAtomicBookingCode(request.getCheckInDate()));
        booking.setGuestId(guest.getId());
        booking.setCheckInDate(request.getCheckInDate());
        booking.setCheckOutDate(request.getCheckOutDate());
        booking.setStatus(request.getDepositAmount().compareTo(BigDecimal.ZERO) > 0 ? BookingStatus.CONFIRMED : BookingStatus.PENDING);
        booking.setSourceType(request.getSourceType());
        booking.setDepositAmount(request.getDepositAmount());
        booking.setSpecialRequests(request.getSpecialRequests());

        BigDecimal totalAmount = BigDecimal.ZERO;

        for (BookingItemRequest itemReq : request.getItems()) {
            RoomType roomType = roomTypeRepository.findByIdAndDeletedFalse(itemReq.getRoomTypeId())
                    .orElseThrow(() -> new BusinessException(PropertyErrorCode.ROOM_TYPE_NOT_FOUND));

            BigDecimal nightlyRate = roomType.getBasePrice();
            BigDecimal subtotal = nightlyRate.multiply(BigDecimal.valueOf(nights));
            totalAmount = totalAmount.add(subtotal);

            BookingItem item = new BookingItem();
            item.setRoomTypeId(roomType.getId());
            item.setNightlyRate(nightlyRate);
            item.setSubtotal(subtotal);
            item.setAdults(itemReq.getAdults());
            item.setChildren(itemReq.getChildren());

            booking.addItem(item);
        }

        booking.setTotalAmount(totalAmount);
        Booking savedBooking = bookingRepository.save(booking);

        billingServiceImpl.initializeBookingBilling(savedBooking);

        if (savedBooking.getStatus() == BookingStatus.PENDING)
        {
            RBlockingQueue<String> blockingQueue = redissonClient.getBlockingQueue("queue:booking:pending-expiration");
            RDelayedQueue<String> delayedQueue = redissonClient.getDelayedQueue(blockingQueue);

            delayedQueue.offer(savedBooking.getId(), 5, TimeUnit.MINUTES);
            log.info("[BookingService] Đã kích hoạt giữ chỗ 5 phút cho đơn: {}", savedBooking.getBookingCode());
        }

        // Khởi tạo hóa đơn ghi nhận Tiền phòng gốc và Tiền cọc (nếu có)
        billingServiceImpl.initializeBookingBilling(savedBooking);

        BookingCreatedEvent createdEvent = BookingCreatedEvent.builder()
                .bookingId(savedBooking.getId())
                .bookingCode(savedBooking.getBookingCode())
                .guestId(savedBooking.getGuestId())
                .checkInDate(savedBooking.getCheckInDate())
                .checkOutDate(savedBooking.getCheckOutDate())
                .totalAmount(savedBooking.getTotalAmount())
                .depositAmount(savedBooking.getDepositAmount())
                .status(savedBooking.getStatus())
                .sourceType(savedBooking.getSourceType())
                .build();

        sendKafkaEvent(BookingKafkaConfig.TOPIC_BOOKING_EVENTS, createdEvent);
        return enrichBookingDetail(savedBooking);
    }

    // =========================================================================
    // 2. CHECK-IN (BỌC LOCK TRÊN TỪNG PHÒNG VẬT LÝ ĐỂ CHỐNG GÁN TRÙNG)
    // =========================================================================

    @Override
    @Transactional
    public BookingDetailResponse checkIn(String bookingId, CheckInRequest request) {
        log.info("[BookingService] Check-in đơn đặt phòng ID: {}", bookingId);

        Booking booking = findBookingWithItems(bookingId);
        stateValidator.validateTransition(booking.getStatus(), BookingStatus.CHECKED_IN);

        Map<String, String> assignmentMap = new HashMap<>();
        Set<String> assignedRooms = new HashSet<>();

        for (CheckInRequest.RoomAssignment assignment : request.getRoomAssignments()) {
            if (!assignedRooms.add(assignment.getRoomId())) {
                throw new BusinessException(PropertyErrorCode.CANNOT_MANUALLY_OCCUPY_ROOM);
            }
            assignmentMap.put(assignment.getBookingItemId(), assignment.getRoomId());
        }

        for (BookingItem item : booking.getItems()) {
            String roomId = assignmentMap.get(item.getBookingItemId());
            if (roomId == null) {
                roomId = assignmentMap.get(item.getId());
            }
            if (roomId == null) {
                throw new BusinessException(BookingErrorCode.ROOM_NOT_AVAILABLE);
            }

            Room room = roomRepository.findByIdAndDeletedFalse(roomId)
                    .orElseThrow(() -> new BusinessException(PropertyErrorCode.ROOM_NOT_FOUND));

            if (!room.getRoomType().getRoomTypeId().equals(item.getRoomTypeId())) {
                throw new BusinessException(PropertyErrorCode.CANNOT_CHANGE_ROOM_TYPE_WHEN_OCCUPIED);
            }

            if (room.getStatus() != RoomStatus.VACANT_CLEAN) {
                throw new BusinessException(PropertyErrorCode.INVALID_ROOM_STATUS_TRANSITION);
            }

            if (bookingItemRepository.existsConflictingRoomAssignment(
                    roomId, item.getBookingItemId(), HOLD_STATUSES, booking.getCheckInDate(), booking.getCheckOutDate())) {
                throw new BusinessException(BookingErrorCode.ROOM_NOT_AVAILABLE);
            }

            item.setRoomId(roomId);
            room.setStatus(RoomStatus.OCCUPIED);
            roomRepository.save(room);
        }

        booking.setStatus(BookingStatus.CHECKED_IN);
        Booking updatedBooking = bookingRepository.save(booking);

        List<String> assignedRoomIds = booking.getItems().stream()
                .map(BookingItem::getRoomId)
                .filter(Objects::nonNull)
                .toList();

        BookingCheckedInEvent checkedInEvent = BookingCheckedInEvent.builder()
                .bookingId(updatedBooking.getId())
                .bookingCode(updatedBooking.getBookingCode())
                .guestId(updatedBooking.getGuestId())
                .assignedRoomIds(assignedRoomIds)
                .build();

        sendKafkaEvent(BookingKafkaConfig.TOPIC_BOOKING_EVENTS, checkedInEvent);
        return enrichBookingDetail(updatedBooking);
    }

    // =========================================================================
    // 3. CHECK-OUT
    // =========================================================================

    @Override
    @Transactional
    public BookingDetailResponse checkOut(String bookingId, CheckOutRequest request) {
        log.info("[BookingService] Check-out đơn ID: {}", bookingId);

        Booking booking = findBookingWithItems(bookingId);
        stateValidator.validateTransition(booking.getStatus(), BookingStatus.CHECKED_OUT);

        // Chốt chặn 1: Mọi phụ phí (minibar, giặt ủi, hư hại...) phải được ghi nhận vào hóa đơn trước khi Check-out
        if (request.getDamageSurcharge() != null && request.getDamageSurcharge().compareTo(BigDecimal.ZERO) > 0) {
            log.warn("[BookingService] Phát hiện phụ phí phát sinh {} chưa được thanh toán qua hóa đơn!", request.getDamageSurcharge());
            throw new BusinessException(BookingErrorCode.BOOKING_NOT_SETTLED);
        }

        // Chốt chặn 2: Toàn bộ hóa đơn phải được tất toán đủ (balance <= 0)
        if (!billingServiceImpl.isBookingSettled(booking.getId())) {
            log.warn("[BookingService] Đơn đặt phòng {} chưa thanh toán đủ số dư, từ chối Check-out!", booking.getBookingCode());
            throw new BusinessException(BookingErrorCode.BOOKING_NOT_SETTLED);
        }

        for (BookingItem item : booking.getItems()) {
            if (item.getRoomId() != null) {
                roomRepository.findByIdAndDeletedFalse(item.getRoomId()).ifPresent(room -> {
                    room.setStatus(RoomStatus.VACANT_DIRTY);
                    roomRepository.save(room);
                    // Tự động sinh Task dọn phòng trả (CHECKOUT_CLEAN) cho bộ phận Buồng phòng
                    housekeepingService.autoCreateCheckoutTask(room.getId());
                });
            }
        }

        booking.setStatus(BookingStatus.CHECKED_OUT);
        Booking updatedBooking = bookingRepository.save(booking);

        guestService.incrementTotalStays(booking.getGuestId());

        return enrichBookingDetail(updatedBooking);
    }

    // =========================================================================
    // 4. HỦY ĐƠN
    // =========================================================================

    @Override
    @Transactional
    public BookingDetailResponse cancelBooking(String bookingId, BookingCancelRequest request) {
        log.info("[BookingService] Hủy đơn đặt phòng ID: {}", bookingId);

        Booking booking = findBookingWithItems(bookingId);
        stateValidator.validateTransition(booking.getStatus(), BookingStatus.CANCELLED);

        booking.setStatus(BookingStatus.CANCELLED);
        booking.setCancelReason(request.getReason());
        booking.setCancelledAt(Instant.now());

        Booking updatedBooking = bookingRepository.save(booking);
        return enrichBookingDetail(updatedBooking);
    }

    // =========================================================================
    // 5. TRUY VẤN & TÌM KIẾM
    // =========================================================================

    @Override
    public BookingDetailResponse getBookingById(String id) {
        return enrichBookingDetail(findBookingWithItems(id));
    }

    @Override
    public BookingDetailResponse getBookingByCode(String bookingCode) {
        Booking booking = bookingRepository.findByBookingCodeAndDeletedFalse(bookingCode)
                .orElseThrow(() -> new BusinessException(BookingErrorCode.BOOKING_NOT_FOUND));
        return enrichBookingDetail(booking);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<BookingResponse> searchBookings(BookingSearchCriteria criteria, Pageable pageable) {
        String keyword = (criteria != null) ? criteria.getKeyword() : null;
        BookingStatus status = (criteria != null) ? criteria.getStatus() : null;
        LocalDate checkInFrom = (criteria != null) ? criteria.getCheckInDateFrom() : null;
        LocalDate checkInTo = (criteria != null) ? criteria.getCheckInDateTo() : null;
        // 1. Phân trang và tìm kiếm ở tầng Database
        Page<Booking> page = bookingRepository.searchBookings(keyword, status, checkInFrom, checkInTo, pageable);
        // 2. Chuyển sang DTO danh sách
        List<BookingResponse> responses = page.getContent().stream()
                .map(bookingMapper::toResponse)
                .toList();
        // 3. Batch-enrich thông tin Guest (1 query duy nhất cho toàn bộ trang 20 phần tử - Zero N+1)
        enrichGuestInfoForResponses(responses);
        return PageResponse.from(new PageImpl<>(responses, pageable, page.getTotalElements()));
    }

    @Override
    public List<RoomAvailabilityResponse> checkAvailability(LocalDate checkInDate, LocalDate checkOutDate) {
        List<RoomType> roomTypes = roomTypeRepository.findAllByActiveTrueAndDeletedFalse();
        List<RoomAvailabilityResponse> results = new ArrayList<>();

        for (RoomType rt : roomTypes) {
            long totalPhysical = roomRepository.countByRoomTypeIdAndActiveTrueAndDeletedFalse(rt.getId());
            long bookedCount = bookingItemRepository.countBookedRoomsByRoomTypeAndDateRange(
                    rt.getId(), HOLD_STATUSES, checkInDate, checkOutDate);

            long available = Math.max(0, totalPhysical - bookedCount);

            results.add(RoomAvailabilityResponse.builder()
                    .roomTypeId(rt.getId())
                    .roomTypeName(rt.getName())
                    .roomTypeCode(rt.getCode())
                    .basePrice(rt.getBasePrice())
                    .maxOccupancy(rt.getMaxOccupancy())
                    .availableRoomsCount((int) available)
                    .build());
        }

        return results;
    }

    @Override
    @Transactional
    public BookingDetailResponse markNoShow(String bookingId, NoShowRequest request) {
        log.info("[BookingService] Đánh dấu No-Show cho đơn ID: {}", bookingId);

        Booking booking = findBookingWithItems(bookingId);

        stateValidator.validateTransition(booking.getStatus(), BookingStatus.NO_SHOW);

        booking.setStatus(BookingStatus.NO_SHOW);
        String note = (request != null && request.getNote() != null)
                ? request.getNote()
                : "Khách không đến nhận phòng theo lịch hẹn (No-Show)";

        booking.setSpecialRequests(booking.getSpecialRequests() != null
                ? booking.getSpecialRequests() + " | [NO-SHOW NOTE]: " + note
                : "[NO-SHOW NOTE]: " + note);

        Booking updatedBooking = bookingRepository.save(booking);

        log.info("[BookingService] Đơn {} đã chuyển sang NO_SHOW, giải phóng giữ chỗ thành công", booking.getBookingCode());
        return enrichBookingDetail(updatedBooking);
    }

    private Booking findBookingWithItems(String id) {
        return bookingRepository.findByIdWithItems(id)
                .orElseThrow(() -> new BusinessException(BookingErrorCode.BOOKING_NOT_FOUND));
    }

    /**
     * Sinh mã booking duy nhất chuẩn O(1) không cần lặp DB
     */
    private String generateAtomicBookingCode(LocalDate checkInDate) {
        String datePart = checkInDate.format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        long seq = redissonClient.getAtomicLong("seq:booking:" + datePart).incrementAndGet();
        return String.format("BK-%s-%04d", datePart, seq);
    }

    private BookingDetailResponse enrichBookingDetail(Booking booking) {
        BookingDetailResponse response = bookingMapper.toDetailResponse(booking);

        guestRepository.findByIdAndDeletedFalse(booking.getGuestId()).ifPresent(guest -> {
            response.setGuestName(guest.getFullName());
            response.setGuestPhone(guest.getPhoneNumber());
            response.setGuestEmail(guest.getEmail());
        });

        if (response.getItems() != null) {
            for (var itemResp : response.getItems()) {
                roomTypeRepository.findByIdAndDeletedFalse(itemResp.getRoomTypeId())
                        .ifPresent(rt -> itemResp.setRoomTypeName(rt.getName()));
                if (itemResp.getRoomId() != null) {
                    roomRepository.findByIdAndDeletedFalse(itemResp.getRoomId())
                            .ifPresent(r -> itemResp.setRoomNumber(r.getRoomNumber()));
                }
            }
        }
        return response;
    }

    private void enrichGuestInfoForResponses(List<BookingResponse> responses) {
        Set<String> guestIds = responses.stream().map(BookingResponse::getGuestId).collect(Collectors.toSet());
        Map<String, Guest> guestMap = guestRepository.findAllById(guestIds).stream()
                .collect(Collectors.toMap(Guest::getId, g -> g));

        for (BookingResponse resp : responses) {
            Guest g = guestMap.get(resp.getGuestId());
            if (g != null) {
                resp.setGuestName(g.getFullName());
                resp.setGuestPhone(g.getPhoneNumber());
            }
        }
    }

    private void sendKafkaEvent(String topic, Object event) {
        try {
            kafkaTemplate.send(topic, event);
        } catch (Exception e) {
            log.error("[BookingService] Lỗi gửi sự kiện Kafka: {}", e.getMessage());
        }
    }
}