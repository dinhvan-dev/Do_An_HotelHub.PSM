package com.hotelhub.booking.service;

import com.hotelhub.assistant.exception.AssistantErrorCode;
import com.hotelhub.assistant.repository.AssistantBookingDraftRepository;
import com.hotelhub.billing.enums.PaymentMethod;
import com.hotelhub.billing.enums.PaymentType;
import com.hotelhub.billing.repository.PaymentRepository;
import com.hotelhub.billing.repository.PaymentSummaryProjection;
import com.hotelhub.billing.service.BillingService;
import com.hotelhub.billing.service.WalletService;
import com.hotelhub.booking.config.BookingKafkaConfig;
import com.hotelhub.booking.domain.*;
import com.hotelhub.booking.dto.request.*;
import com.hotelhub.booking.dto.response.*;
import com.hotelhub.booking.event.BookingCancelledEvent;
import com.hotelhub.booking.event.BookingCheckedInEvent;
import com.hotelhub.booking.event.BookingCheckedOutEvent;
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
import com.hotelhub.property.domain.RoomCategory;
import com.hotelhub.property.domain.RoomStatus;
import com.hotelhub.property.domain.RoomType;
import com.hotelhub.property.domain.RoomViewType;
import com.hotelhub.property.dto.response.RoomResponse;
import com.hotelhub.property.exception.PropertyErrorCode;
import com.hotelhub.property.mapper.PropertyMapper;
import com.hotelhub.property.repository.RoomRepository;
import com.hotelhub.property.repository.RoomTypeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RBlockingQueue;
import org.redisson.api.RDelayedQueue;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static com.hotelhub.booking.domain.BookingStatus.HOLD_STATUSES;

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
    private final PropertyMapper propertyMapper;
    private final BookingStateValidator stateValidator;
    private final BillingService billingService;
    private final WalletService walletService;
    private final PaymentRepository paymentRepository;
    private final RoomAutoAssigner roomAutoAssigner;
    private final RedissonClient redissonClient;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final HousekeepingService housekeepingService;
    private final TransactionTemplate transactionTemplate;
    private final AssistantBookingDraftRepository assistantDrafts;

    private record DraftConfirmation(String ownerId, String id, BigDecimal expectedTotal) {}

    // =========================================================================
    // 1. TẠO MỚI ĐƠN ĐẶT PHÒNG (KHÓA NGOÀI TRANSACTION BẰNG TRANSACTION_TEMPLATE)
    // =========================================================================

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public BookingDetailResponse createBooking(BookingCreateRequest request) {
        log.info("[BookingService] Bắt đầu quy trình tạo đơn đặt phòng cho khách ID: {}", request.getGuestId());
        return executeLockedCreateBooking(
                () -> requireBookingGuest(request.getGuestId()),
                request.getCheckInDate(),
                request.getCheckOutDate(),
                request.getExpectedCheckInTime(),
                request.getExpectedCheckOutTime(),
                request.getItems(),
                request.getSourceType(),
                request.getDepositAmount(),
                request.isWaitForOnlinePayment() ? PaymentMethod.VN_PAY : PaymentMethod.CASH,
                false,
                false,
                request.getFloorPreference(),
                request.getViewPreference(),
                request.isPreferAdjacentRooms(),
                request.isPreferQuietRoom(),
                request.getSpecialRequests(),
                null
        );
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public BookingDetailResponse createGuestBooking(String userId, GuestBookingCreateRequest request) {
        log.info("[BookingService] Khách hàng userId={} tạo đơn đặt phòng trực tuyến", userId);
        Guest guest = resolveBookingGuest(userId, request);
        return createGuestBooking(request, () -> requireBookingGuest(guest.getId()), null);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public BookingDetailResponse confirmGuestBooking(String userId, GuestBookingCreateRequest request,
                                                     String draftId, BigDecimal expectedTotal) {
        return createGuestBooking(request, () -> resolveBookingGuest(userId, request),
                new DraftConfirmation(userId, draftId, expectedTotal));
    }

    private Guest resolveBookingGuest(String userId, GuestBookingCreateRequest request) {
        return guestService.resolveOrCreateGuestForUser(
                userId,
                request.getFullName(),
                request.getPhoneNumber(),
                request.getEmail(),
                request.getIdType(),
                request.getIdNumber()
        );
    }

    private Guest requireBookingGuest(String guestId) {
        return guestRepository.findByIdAndDeletedFalse(guestId)
                .orElseThrow(() -> new BusinessException(GuestErrorCode.GUEST_NOT_FOUND));
    }

    private BookingDetailResponse createGuestBooking(GuestBookingCreateRequest request, Supplier<Guest> guest,
                                                     DraftConfirmation draft) {
        PaymentMethod resolvedMethod = request.getPaymentMethod() != null
                ? request.getPaymentMethod()
                : (request.isPayDepositOnline() ? PaymentMethod.VN_PAY : PaymentMethod.CASH);
        if (resolvedMethod == PaymentMethod.BANK_TRANSFER) {
            throw new BusinessException(com.hotelhub.common.exception.CommonErrorCode.INVALID_REQUEST,
                    "Chuyển khoản tại quầy chỉ áp dụng khi trả phòng.");
        }

        return executeLockedCreateBooking(
                guest,
                request.getCheckInDate(),
                request.getCheckOutDate(),
                request.getExpectedCheckInTime(),
                request.getExpectedCheckOutTime(),
                request.getItems(),
                SourceType.WEBSITE,
                null,
                resolvedMethod,
                request.isPayFullAmount(),
                true,
                request.getFloorPreference(),
                request.getViewPreference(),
                request.isPreferAdjacentRooms(),
                request.isPreferQuietRoom(),
                request.getSpecialRequests(),
                draft
        );
    }

    private BookingDetailResponse executeLockedCreateBooking(
            Supplier<Guest> guestSupplier,
            LocalDate checkInDate,
            LocalDate checkOutDate,
            LocalTime expectedCheckInTime,
            LocalTime expectedCheckOutTime,
            List<BookingItemRequest> requestedItems,
            SourceType sourceType,
            BigDecimal explicitDepositAmount,
            PaymentMethod paymentMethod,
            boolean payFullAmount,
            boolean isGuestSelfService,
            FloorPreference floorPreference,
            RoomViewType viewPreference,
            boolean preferAdjacentRooms,
            boolean preferQuietRoom,
            String specialRequests,
            DraftConfirmation confirmation
    ) {
        Set<String> lockKeys = new TreeSet<>();
        for (BookingItemRequest itemReq : requestedItems) {
            if (itemReq.getRoomTypeId() != null && !itemReq.getRoomTypeId().isBlank()) {
                lockKeys.add(String.format("lock:roomtype:%s", itemReq.getRoomTypeId().trim()));
            }
            if (itemReq.getRoomId() != null && !itemReq.getRoomId().isBlank()) {
                lockKeys.add(String.format("lock:room:%s", itemReq.getRoomId().trim()));
            }
        }

        List<RLock> lockList = lockKeys.stream()
                .map(redissonClient::getLock)
                .toList();

        RLock multiLock = redissonClient.getMultiLock(lockList.toArray(new RLock[0]));

        BookingDetailResponse detailResponse;
        BookingCreatedEvent createdEvent;

        try {
            boolean acquired = multiLock.tryLock(5, 15, TimeUnit.SECONDS);
            if (!acquired) {
                log.warn("[BookingService] Không thể lấy khóa phân tán cho các loại phòng!");
                throw new BusinessException(BookingErrorCode.BOOKING_CONCURRENT_LOCK_FAILED);
            }

            // Mở Transaction độc lập BÊN TRONG Lock -> Commit hoàn tất vào PostgreSQL trước khi nhả Lock!
            record CreatedBookingOutput(BookingDetailResponse response, BookingCreatedEvent event) {}

            CreatedBookingOutput output = transactionTemplate.execute(status -> {
                var draft = confirmation == null ? null
                        : assistantDrafts.findOneByIdAndOwnerId(confirmation.id(), confirmation.ownerId())
                                .orElseThrow(() -> new BusinessException(AssistantErrorCode.DRAFT_NOT_FOUND));
                if (draft != null) {
                    draft.requireMatchingStay(checkInDate, checkOutDate, requestedItems);
                    if (draft.getBookingId() != null) {
                        return new CreatedBookingOutput(getMyBookingById(confirmation.ownerId(), draft.getBookingId()), null);
                    }
                    draft.requireOpen();
                }

                Guest guest = guestSupplier.get();

                if (guest.getStatus() == GuestStatus.BLACKLISTED) {
                    throw new BusinessException(GuestErrorCode.GUEST_IS_BLACKLISTED);
                }

                // Chống spam giữ phòng 0 đồng cho luồng khách tự đặt thanh toán tiền mặt tại khách sạn
                if (isGuestSelfService && paymentMethod == PaymentMethod.CASH) {
                    long activeGuestBookings = bookingRepository.countByGuestIdAndStatusInAndDeletedFalse(
                            guest.getId(), List.of(BookingStatus.PENDING, BookingStatus.CONFIRMED));
                    if (activeGuestBookings >= 3) {
                        throw new BusinessException(
                                com.hotelhub.common.exception.CommonErrorCode.INVALID_REQUEST,
                                "Bạn đang có quá nhiều đơn đặt phòng chưa hoàn tất (tối đa 3 đơn hoạt động cùng lúc). Vui lòng hoàn tất hoặc hủy đơn cũ trước khi đặt thêm."
                        );
                    }
                }

                CheckInPolicy.requireOpen(checkInDate, expectedCheckInTime);
                long nights = ChronoUnit.DAYS.between(checkInDate, checkOutDate);
                if (nights <= 0) {
                    throw new BusinessException(BookingErrorCode.INVALID_BOOKING_DATES);
                }

                // Tổng hợp số lượng phòng yêu cầu theo từng loại phòng (hỗ trợ quantity >= 1)
                Map<String, Long> roomTypeCounts = new TreeMap<>();
                for (BookingItemRequest itemReq : requestedItems) {
                    int qty = (itemReq.getQuantity() != null && itemReq.getQuantity() > 0) ? itemReq.getQuantity() : 1;
                    roomTypeCounts.merge(itemReq.getRoomTypeId(), (long) qty, Long::sum);
                }

                // Pin prices and serialize stock checks across booking transactions in a stable order.
                Map<String, RoomType> lockedTypes = new HashMap<>();
                for (Map.Entry<String, Long> entry : roomTypeCounts.entrySet()) {
                    String roomTypeId = entry.getKey();
                    long requiredCount = entry.getValue();

                    roomTypeRepository.findForBookingById(roomTypeId).ifPresent(type -> lockedTypes.put(roomTypeId, type));
                    long totalPhysical = roomRepository.countByRoomTypeIdAndStatusNotAndActiveTrueAndDeletedFalse(
                            roomTypeId, RoomStatus.MAINTENANCE);
                    long currentlyBooked = bookingItemRepository.countBookedRoomsByRoomTypeAndDateRange(
                            roomTypeId, HOLD_STATUSES, checkInDate, checkOutDate);

                    long available = totalPhysical - currentlyBooked;
                    if (available < requiredCount) {
                        throw new BusinessException(BookingErrorCode.ROOM_NOT_AVAILABLE);
                    }
                }

                Booking booking = new Booking();
                booking.setBookingCode(generateAtomicBookingCode(checkInDate));
                booking.setGuestId(guest.getId());
                booking.setCheckInDate(checkInDate);
                booking.setCheckOutDate(checkOutDate);
                booking.setExpectedCheckInTime(expectedCheckInTime);
                booking.setExpectedCheckOutTime(expectedCheckOutTime);
                booking.setSourceType(sourceType != null ? sourceType : SourceType.DIRECT);
                booking.setFloorPreference(floorPreference != null ? floorPreference : FloorPreference.ANY);
                booking.setViewPreference(viewPreference);
                booking.setPreferAdjacentRooms(preferAdjacentRooms);
                booking.setPreferQuietRoom(preferQuietRoom);
                booking.setSpecialRequests(specialRequests);

                BigDecimal totalAmount = BigDecimal.ZERO;
                Set<String> selectedRoomIdsInRequest = new HashSet<>();

                for (BookingItemRequest itemReq : requestedItems) {
                    RoomType roomType = Optional.ofNullable(lockedTypes.get(itemReq.getRoomTypeId()))
                            .orElseThrow(() -> new BusinessException(PropertyErrorCode.ROOM_TYPE_NOT_FOUND));

                    if (!roomType.isActive()
                            || (roomType.getRoomCategory() != null
                            && (!roomType.getRoomCategory().isActive() || roomType.getRoomCategory().isDeleted()))) {
                        throw new BusinessException(
                                BookingErrorCode.ROOM_NOT_AVAILABLE,
                                "Loại phòng hoặc hạng phòng này hiện đã tạm ngừng kinh doanh"
                        );
                    }

                    int adults = itemReq.getAdults() != null ? itemReq.getAdults() : 1;
                    int children = itemReq.getChildren() != null ? itemReq.getChildren() : 0;
                    int maxTotalGuests = RoomType.totalGuestCapacity(roomType.getMaxOccupancy(),
                            roomType.getExtraAdultsAllowed(), roomType.getExtraChildrenAllowed());
                    if (adults + children > maxTotalGuests) {
                        throw new BusinessException(BookingErrorCode.EXCEEDS_MAX_CAPACITY);
                    }

                    int qty = (itemReq.getQuantity() != null && itemReq.getQuantity() > 0) ? itemReq.getQuantity() : 1;
                    String requestedRoomId = (itemReq.getRoomId() != null && !itemReq.getRoomId().isBlank())
                            ? itemReq.getRoomId().trim()
                            : null;

                    if (requestedRoomId != null) {
                        if (qty > 1) {
                            throw new BusinessException(
                                    com.hotelhub.common.exception.CommonErrorCode.INVALID_REQUEST,
                                    "Khi chọn số phòng cụ thể, mỗi dòng chỉ đặt được 1 phòng"
                            );
                        }
                        if (!selectedRoomIdsInRequest.add(requestedRoomId)) {
                            throw new BusinessException(
                                    com.hotelhub.common.exception.CommonErrorCode.INVALID_REQUEST,
                                    "Không thể chọn trùng một số phòng nhiều lần trong cùng đơn đặt phòng"
                            );
                        }
                        Room selectedRoom = roomRepository.findByIdForUpdate(requestedRoomId)
                                .orElseThrow(() -> new BusinessException(PropertyErrorCode.ROOM_NOT_FOUND));

                        if (!selectedRoom.isActive() || selectedRoom.getStatus() == RoomStatus.MAINTENANCE) {
                            throw new BusinessException(
                                    BookingErrorCode.ROOM_NOT_AVAILABLE,
                                    "Phòng " + selectedRoom.getRoomNumber() + " hiện đang tạm ngưng hoặc bảo trì, vui lòng chọn phòng khác"
                            );
                        }
                        if (selectedRoom.getRoomType() == null
                                || !selectedRoom.getRoomType().getId().equals(roomType.getId())) {
                            throw new BusinessException(
                                    com.hotelhub.common.exception.CommonErrorCode.INVALID_REQUEST,
                                    "Phòng " + selectedRoom.getRoomNumber() + " không thuộc loại phòng đã chọn"
                            );
                        }
                        if (bookingItemRepository.existsConflictingRoomAssignment(
                                selectedRoom.getId(), null, HOLD_STATUSES, checkInDate, checkOutDate)) {
                            throw new BusinessException(
                                    BookingErrorCode.ROOM_NOT_AVAILABLE,
                                    "Phòng " + selectedRoom.getRoomNumber() + " đã có khách đặt trong khoảng ngày này. Vui lòng chọn số phòng khác"
                            );
                        }
                    }

                    BigDecimal nightlyRate = roomType.getBasePrice();
                    BigDecimal subtotal = BookingPricing.roomSubtotal(nightlyRate, nights);

                    for (int i = 0; i < qty; i++) {
                        totalAmount = totalAmount.add(subtotal);

                        BookingItem item = new BookingItem();
                        item.setRoomTypeId(roomType.getId());
                        item.setRoomId(requestedRoomId);
                        item.setNightlyRate(nightlyRate);
                        item.setSubtotal(subtotal);
                        item.setAdults(adults);
                        item.setChildren(children);

                        booking.addItem(item);
                    }
                }

                if (draft != null && totalAmount.compareTo(confirmation.expectedTotal()) != 0) {
                    throw new BusinessException(AssistantErrorCode.DRAFT_PRICE_CHANGED);
                }
                booking.setTotalAmount(totalAmount);

                // Xác định trạng thái ban đầu & số tiền cọc:
                // - Nếu là khách tự đặt online:
                //   + Chọn Ví HotelHub (WALLET) -> trừ ví ngay (30% cọc hoặc 100% toàn bộ), chốt CONFIRMED tức thì
                //   + Chọn VNPAY -> PENDING (giữ chỗ 5p), deposit = 30% tổng tiền
                //   + Chọn thanh toán tại khách sạn (CASH) -> CONFIRMED, deposit = 0
                // - Nếu là nhân viên tạo:
                //   + waitForOnlinePayment (VN_PAY) -> PENDING chờ VNPAY
                //   + depositAmount > 0 -> CONFIRMED (thu cọc trực tiếp tại quầy), ngược lại PENDING
                BigDecimal walletDebitAmount = BigDecimal.ZERO;
                PaymentType walletPaymentType = PaymentType.DEPOSIT;

                if (isGuestSelfService) {
                    if (paymentMethod == PaymentMethod.WALLET) {
                        BigDecimal computedDeposit = BookingPricing.standardDeposit(totalAmount);
                        booking.setDepositAmount(computedDeposit);
                        booking.setStatus(BookingStatus.CONFIRMED);
                        walletDebitAmount = payFullAmount ? totalAmount : computedDeposit;
                        walletPaymentType = payFullAmount ? PaymentType.FULL_PAYMENT : PaymentType.DEPOSIT;
                    } else if (paymentMethod == PaymentMethod.VN_PAY) {
                        BigDecimal computedDeposit = BookingPricing.standardDeposit(totalAmount);
                        booking.setDepositAmount(computedDeposit);
                        booking.setStatus(BookingStatus.PENDING);
                    } else {
                        booking.setDepositAmount(BigDecimal.ZERO);
                        booking.setStatus(BookingStatus.CONFIRMED);
                    }
                } else {
                    BigDecimal dep = explicitDepositAmount != null ? explicitDepositAmount : BigDecimal.ZERO;
                    booking.setDepositAmount(dep);
                    if (paymentMethod == PaymentMethod.VN_PAY) {
                        booking.setStatus(BookingStatus.PENDING);
                    } else {
                        booking.setStatus(dep.compareTo(BigDecimal.ZERO) > 0 ? BookingStatus.CONFIRMED : BookingStatus.PENDING);
                    }
                }

                Booking savedBooking = bookingRepository.save(booking);
                if (draft != null) draft.confirm(savedBooking.getId());

                // Nếu thanh toán bằng Ví HotelHub: trừ ví TRƯỚC khi khởi tạo billing để không sinh phiếu thu tiền mặt trùng
                if (walletDebitAmount.compareTo(BigDecimal.ZERO) > 0) {
                    String walletDesc = walletPaymentType == PaymentType.FULL_PAYMENT
                            ? "Thanh toán 100% đơn đặt phòng " + savedBooking.getBookingCode() + " bằng Ví HotelHub"
                            : "Đặt cọc 30% đơn đặt phòng " + savedBooking.getBookingCode() + " bằng Ví HotelHub";
                    walletService.debitForBooking(
                            guest.getId(),
                            savedBooking.getId(),
                            savedBooking.getBookingCode(),
                            walletDebitAmount,
                            walletPaymentType,
                            walletDesc
                    );
                }

                // Khởi tạo khoản phí tiền phòng gốc vào hóa đơn (chỉ gọi 1 lần duy nhất)
                billingService.initializeBookingBilling(savedBooking);

                if (savedBooking.getStatus() == BookingStatus.PENDING) {
                    RBlockingQueue<String> blockingQueue = redissonClient.getBlockingQueue("queue:booking:pending-expiration");
                    RDelayedQueue<String> delayedQueue = redissonClient.getDelayedQueue(blockingQueue);

                    delayedQueue.offer(savedBooking.getId(), 5, TimeUnit.MINUTES);
                    log.info("[BookingService] Đã kích hoạt giữ chỗ 5 phút cho đơn: {}", savedBooking.getBookingCode());
                }

                BookingCreatedEvent event = BookingCreatedEvent.builder()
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

                return new CreatedBookingOutput(enrichBookingDetail(savedBooking), event);
            });

            if (output == null) {
                throw new BusinessException(BookingErrorCode.BOOKING_CONCURRENT_LOCK_FAILED);
            }
            detailResponse = output.response();
            createdEvent = output.event();

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(BookingErrorCode.BOOKING_CONCURRENT_LOCK_FAILED);
        } finally {
            if (multiLock.isHeldByCurrentThread()) {
                multiLock.unlock();
            }
        }

        if (createdEvent != null) {
            sendKafkaEvent(BookingKafkaConfig.TOPIC_BOOKING_EVENTS, createdEvent.getBookingId(), createdEvent);
        }
        return detailResponse;
    }

    // =========================================================================
    // 2. SELF-SERVICE QUẢN LÝ ĐƠN CỦA CHÍNH KHÁCH HÀNG (ROLE_GUEST)
    // =========================================================================

    @Override
    public List<BookingNotice> getCheckInNotices(String userId) {
        Guest guest = guestRepository.findByUserIdAndDeletedFalse(userId).orElse(null);
        if (guest == null) return List.of();
        Instant now = Instant.now();
        Instant since = now.minus(7, ChronoUnit.DAYS);
        List<Booking> bookings = bookingRepository.findGuestNotices(guest.getId(),
                now.atZone(CheckInPolicy.ZONE).toLocalDate().plusDays(1), since);
        Set<String> ids = bookings.stream().flatMap(b -> b.getItems().stream())
                .filter(item -> !item.isDeleted()).map(BookingItem::getRoomId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<String, String> rooms = ids.isEmpty() ? Map.of() : roomRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Room::getId, Room::getRoomNumber));
        List<BookingNotice> notices = new ArrayList<>();
        for (Booking booking : bookings) {
            String message = switch (booking.getStatus()) {
                case CANCELLED -> "Đơn đặt phòng đã bị hủy. Xem chi tiết và lý do hủy.";
                case PENDING -> "Đã tạo đơn đặt phòng, đang chờ xác nhận.";
                case CONFIRMED, NO_SHOW -> CheckInPolicy.notice(booking.getStatus(), booking.getCheckInDate(),
                        booking.getExpectedCheckInTime(), now, true);
                default -> null;
            };
            if (message == null && booking.getStatus() == BookingStatus.CONFIRMED
                    && !booking.getCreatedAt().isBefore(since)) message = "Đặt phòng thành công.";
            if (message == null) continue;
            String numbers = booking.getItems().stream().filter(item -> !item.isDeleted())
                    .map(BookingItem::getRoomId).filter(Objects::nonNull).map(rooms::get)
                    .filter(Objects::nonNull).distinct().sorted().collect(Collectors.joining(", "));
            notices.add(new BookingNotice(booking.getId(), booking.getBookingCode(), numbers, message));
        }
        return notices;
    }

    @Override
    public PageResponse<BookingResponse> getMyBookings(String userId, BookingStatus status, Pageable pageable) {
        Guest guest = guestRepository.findByUserIdAndDeletedFalse(userId).orElse(null);
        if (guest == null) {
            return PageResponse.from(Page.empty(pageable));
        }

        Page<Booking> page = bookingRepository.findMyBookings(guest.getId(), status, pageable);
        List<BookingResponse> responses = page.getContent().stream()
                .map(bookingMapper::toResponse)
                .toList();

        enrichBookingListResponses(responses);
        return PageResponse.from(new PageImpl<>(responses, pageable, page.getTotalElements()));
    }

    @Override
    public BookingDetailResponse getMyBookingById(String userId, String bookingId) {
        Guest guest = requireLinkedGuest(userId);
        Booking booking = bookingRepository.findOwnedWithItems(bookingId, guest.getId())
                .orElseThrow(() -> new BusinessException(BookingErrorCode.BOOKING_NOT_FOUND));
        return enrichBookingDetail(booking);
    }

    @Override
    @Transactional
    public BookingDetailResponse cancelMyBooking(String userId, String bookingId, BookingCancelRequest request) {
        Guest guest = requireLinkedGuest(userId);
        Booking booking = bookingRepository.findOwnedForUpdate(bookingId, guest.getId())
                .orElseThrow(() -> new BusinessException(BookingErrorCode.BOOKING_NOT_FOUND));
        if (booking.getStatus() != BookingStatus.PENDING && booking.getStatus() != BookingStatus.CONFIRMED) {
            throw new BusinessException(BookingErrorCode.BOOKING_CANNOT_BE_CANCELLED);
        }

        stateValidator.validateTransition(booking.getStatus(), BookingStatus.CANCELLED);
        CheckInPolicy.requireOpen(booking.getCheckInDate(), booking.getExpectedCheckInTime());
        Instant cancelledAt = Instant.now();
        BigDecimal refundedToWallet = refundCancellation(booking, request, cancelledAt);

        booking.setStatus(BookingStatus.CANCELLED);
        booking.setCancelReason(request.getReason());
        booking.setCancelledAt(cancelledAt);

        Booking updated = bookingRepository.save(booking);
        sendKafkaEvent(
                BookingKafkaConfig.TOPIC_BOOKING_EVENTS,
                updated.getId(),
                BookingCancelledEvent.builder()
                        .bookingId(updated.getId())
                        .bookingCode(updated.getBookingCode())
                        .guestId(updated.getGuestId())
                        .cancelReason(updated.getCancelReason())
                        .depositAmount(updated.getDepositAmount())
                        .build()
        );
        BookingDetailResponse detail = enrichBookingDetail(updated);
        detail.setRefundedToWalletAmount(refundedToWallet);
        return detail;
    }

    // =========================================================================
    // 3. SMART AUTO-ASSIGN (GỢI Ý PHÂN PHÒNG THÔNG MINH LÚC CHECK-IN)
    // =========================================================================

    @Override
    public AutoAssignSuggestionResponse suggestRoomsForBooking(String bookingId) {
        Booking booking = findBookingWithItems(bookingId);
        List<BookingItem> items = booking.getItems() != null ? booking.getItems() : List.of();

        Set<String> roomTypeIds = items.stream()
                .map(BookingItem::getRoomTypeId)
                .collect(Collectors.toSet());

        Map<String, RoomType> roomTypeMap = roomTypeIds.isEmpty()
                ? Map.of()
                : roomTypeRepository.findAllByRoomTypeIdInAndDeletedFalse(roomTypeIds).stream()
                        .collect(Collectors.toMap(RoomType::getId, rt -> rt));

        // 1. Tải danh sách phòng sạch theo từng loại phòng & gom toàn bộ candidateRoomIds để kiểm tra xung đột bằng 1 câu SQL duy nhất (Zero N+1)
        Map<String, List<Room>> cleanRoomsByType = new HashMap<>();
        List<String> allCleanRoomIds = new ArrayList<>();
        for (String roomTypeId : roomTypeIds) {
            List<Room> cleanRooms = roomRepository.findByRoomTypeIdAndStatusAndActiveTrueAndDeletedFalse(
                    roomTypeId, RoomStatus.VACANT_CLEAN);
            cleanRoomsByType.put(roomTypeId, cleanRooms);
            cleanRooms.forEach(r -> allCleanRoomIds.add(r.getId()));
        }

        Set<String> conflictingRoomIds = allCleanRoomIds.isEmpty()
                ? Set.of()
                : new HashSet<>(bookingItemRepository.findConflictingRoomIdsExcludingBooking(
                        allCleanRoomIds, booking.getId(), HOLD_STATUSES, booking.getCheckInDate(), booking.getCheckOutDate()));

        Map<String, List<Room>> candidatesByRoomType = new HashMap<>();
        for (Map.Entry<String, List<Room>> entry : cleanRoomsByType.entrySet()) {
            List<Room> nonConflicting = entry.getValue().stream()
                    .filter(room -> !conflictingRoomIds.contains(room.getId()))
                    .toList();
            candidatesByRoomType.put(entry.getKey(), nonConflicting);
        }

        // Batch-load phòng đã được khách chọn trước / gán sẵn (nếu có) để tránh truy vấn lặp trong vòng for
        Set<String> assignedRoomIds = items.stream()
                .map(BookingItem::getRoomId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, Room> assignedRoomMap = assignedRoomIds.isEmpty()
                ? Map.of()
                : roomRepository.findAllById(assignedRoomIds).stream()
                        .filter(r -> !r.isDeleted())
                        .collect(Collectors.toMap(Room::getId, r -> r));

        RoomAutoAssigner.AssignmentResult assignmentResult = roomAutoAssigner.suggestAssignments(
                booking, candidatesByRoomType, assignedRoomMap);

        List<AutoAssignSuggestionResponse.ItemRoomSuggestion> itemSuggestions = new ArrayList<>();
        boolean allAssignable = true;

        for (BookingItem item : items) {
            RoomType rt = roomTypeMap.get(item.getRoomTypeId());
            RoomCategory cat = rt != null ? rt.getRoomCategory() : null;

            Room preAssignedRoom = item.getRoomId() != null
                    ? assignedRoomMap.get(item.getRoomId())
                    : null;
            String currentRoomNumber = preAssignedRoom != null ? preAssignedRoom.getRoomNumber() : null;

            List<Room> typeCandidates = candidatesByRoomType.getOrDefault(item.getRoomTypeId(), List.of());
            List<RoomResponse> candidateDtos = propertyMapper.toRoomResponseList(typeCandidates);

            Room suggestedEntity = assignmentResult.assignedByItemId().get(item.getId());
            List<String> reasons = assignmentResult.reasonsByItemId().getOrDefault(item.getId(), List.of());

            if (preAssignedRoom != null) {
                boolean preAssignedReady = typeCandidates.stream()
                        .anyMatch(r -> r.getId().equals(preAssignedRoom.getId()));
                if (preAssignedReady) {
                    suggestedEntity = preAssignedRoom;
                    reasons = List.of(
                            "Khách đã chọn đúng Phòng " + preAssignedRoom.getRoomNumber() + " khi đặt phòng",
                            "Trống sạch & sẵn sàng nhận phòng"
                    );
                } else {
                    String statusNote = preAssignedRoom.getStatus() != null
                            ? preAssignedRoom.getStatus().name()
                            : "chưa sẵn sàng";
                    reasons = List.of(
                            "Khách đã chọn trước Phòng " + preAssignedRoom.getRoomNumber()
                                    + " (hiện trạng thái " + statusNote + " — cần dọn sạch hoặc đổi phòng trống sạch khác)"
                    );
                    if (candidateDtos.isEmpty()) {
                        allAssignable = false;
                    }
                }
            } else if (suggestedEntity == null) {
                allAssignable = false;
            }

            RoomResponse suggestedDto = suggestedEntity != null ? propertyMapper.toResponse(suggestedEntity) : null;

            itemSuggestions.add(AutoAssignSuggestionResponse.ItemRoomSuggestion.builder()
                    .bookingItemId(item.getId())
                    .roomTypeId(item.getRoomTypeId())
                    .roomTypeName(rt != null ? rt.getName() : null)
                    .roomCategoryName(cat != null ? cat.getName() : null)
                    .bedConfiguration(rt != null ? rt.getBedConfiguration() : null)
                    .adults(item.getAdults())
                    .children(item.getChildren())
                    .currentAssignedRoomId(item.getRoomId())
                    .currentAssignedRoomNumber(currentRoomNumber)
                    .suggestedRoom(suggestedDto)
                    .matchReasons(reasons)
                    .candidateRooms(candidateDtos)
                    .build());
        }

        return AutoAssignSuggestionResponse.builder()
                .bookingId(booking.getId())
                .bookingCode(booking.getBookingCode())
                .floorPreference(booking.getFloorPreference())
                .viewPreference(booking.getViewPreference())
                .preferAdjacentRooms(booking.isPreferAdjacentRooms())
                .preferQuietRoom(booking.isPreferQuietRoom())
                .specialRequests(booking.getSpecialRequests())
                .allItemsAssignable(allAssignable)
                .itemSuggestions(itemSuggestions)
                .build();
    }

    // =========================================================================
    // 4. CHECK-IN (BỌC REDIS LOCK TRÊN TỪNG PHÒNG VẬT LÝ ĐỂ CHỐNG GÁN TRÙNG)
    // =========================================================================

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public BookingDetailResponse checkIn(String bookingId, CheckInRequest request) {
        log.info("[BookingService] Check-in đơn đặt phòng ID: {}", bookingId);

        // Gom đủ cả phòng truyền mới trong request lẫn phòng đã gán sẵn trên booking (tránh thiếu khóa fallback)
        Set<String> roomIdsToLock = new TreeSet<>();
        if (request.getRoomAssignments() != null) {
            request.getRoomAssignments().stream()
                    .map(CheckInRequest.RoomAssignment::getRoomId)
                    .filter(Objects::nonNull)
                    .forEach(roomIdsToLock::add);
        }
        Booking bookingSnapshot = findBookingWithItems(bookingId);
        if (bookingSnapshot.getItems() != null) {
            bookingSnapshot.getItems().stream()
                    .map(BookingItem::getRoomId)
                    .filter(Objects::nonNull)
                    .forEach(roomIdsToLock::add);
        }
        if (roomIdsToLock.isEmpty()) {
            throw new BusinessException(BookingErrorCode.ROOM_NOT_AVAILABLE);
        }

        List<RLock> lockList = roomIdsToLock.stream()
                .map(roomId -> redissonClient.getLock("lock:room:" + roomId))
                .toList();

        RLock multiLock = redissonClient.getMultiLock(lockList.toArray(new RLock[0]));

        BookingDetailResponse detailResponse;
        BookingCheckedInEvent checkedInEvent;

        try {
            boolean acquired = multiLock.tryLock(5, 15, TimeUnit.SECONDS);
            if (!acquired) {
                throw new BusinessException(BookingErrorCode.BOOKING_CONCURRENT_LOCK_FAILED);
            }

            record CheckedInOutput(BookingDetailResponse response, BookingCheckedInEvent event) {}

            CheckedInOutput output = transactionTemplate.execute(status -> {
                Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                        .orElseThrow(() -> new BusinessException(BookingErrorCode.BOOKING_NOT_FOUND));
                stateValidator.validateTransition(booking.getStatus(), BookingStatus.CHECKED_IN);
                CheckInPolicy.requireOpen(booking.getCheckInDate(), booking.getExpectedCheckInTime());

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
                        roomId = item.getRoomId();
                    }
                    if (roomId == null) {
                        throw new BusinessException(BookingErrorCode.ROOM_NOT_AVAILABLE);
                    }

                    Room room = roomRepository.findByIdForUpdate(roomId)
                            .orElseThrow(() -> new BusinessException(PropertyErrorCode.ROOM_NOT_FOUND));

                    if (!room.isActive() || !room.getRoomType().isActive() || room.getRoomType().isDeleted()) {
                        throw new BusinessException(BookingErrorCode.ROOM_NOT_AVAILABLE);
                    }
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
                booking.setActualCheckInDate(LocalDate.now(CheckInPolicy.ZONE));
                Booking updatedBooking = bookingRepository.save(booking);

                List<String> assignedRoomIds = booking.getItems().stream()
                        .map(BookingItem::getRoomId)
                        .filter(Objects::nonNull)
                        .toList();

                BookingCheckedInEvent event = BookingCheckedInEvent.builder()
                        .bookingId(updatedBooking.getId())
                        .bookingCode(updatedBooking.getBookingCode())
                        .guestId(updatedBooking.getGuestId())
                        .assignedRoomIds(assignedRoomIds)
                        .build();

                return new CheckedInOutput(enrichBookingDetail(updatedBooking), event);
            });

            if (output == null) {
                throw new BusinessException(BookingErrorCode.BOOKING_CONCURRENT_LOCK_FAILED);
            }
            detailResponse = output.response();
            checkedInEvent = output.event();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(BookingErrorCode.BOOKING_CONCURRENT_LOCK_FAILED);
        } finally {
            if (multiLock.isHeldByCurrentThread()) {
                multiLock.unlock();
            }
        }

        sendKafkaEvent(BookingKafkaConfig.TOPIC_BOOKING_EVENTS, checkedInEvent.getBookingId(), checkedInEvent);
        return detailResponse;
    }

    // =========================================================================
    // 5. CHECK-OUT
    // =========================================================================

    @Override
    @Transactional
    public BookingDetailResponse checkOut(String bookingId, CheckOutRequest request) {
        log.info("[BookingService] Check-out đơn ID: {}", bookingId);

        Booking booking = lockBookingForCheckout(bookingId);
        if (booking.getStatus() == BookingStatus.CHECKED_OUT) {
            return enrichBookingDetail(booking);
        }
        List<String> roomIds = prepareCheckout(booking, request.getMinibarByRoom());

        if (request.getDamageSurcharge() != null && request.getDamageSurcharge().compareTo(BigDecimal.ZERO) > 0) {
            log.warn("[BookingService] Phát hiện phụ phí phát sinh {} chưa được thanh toán qua hóa đơn!", request.getDamageSurcharge());
            throw new BusinessException(BookingErrorCode.BOOKING_NOT_SETTLED);
        }

        boolean paidInFull = billingService.isBookingPaidInFull(bookingId);
        if (!paidInFull && request.getSettlement() != null) {
            billingService.settleAtCheckout(booking, request.getSettlement(), request.getNote());
            paidInFull = billingService.isBookingPaidInFull(bookingId);
        }
        if (!paidInFull) {
            log.warn("[BookingService] Đơn đặt phòng {} chưa thanh toán đủ số dư, từ chối Check-out!", booking.getBookingCode());
            throw new BusinessException(BookingErrorCode.BOOKING_NOT_SETTLED);
        }

        for (String roomId : roomIds.stream().distinct().sorted().toList()) {
            Room room = roomRepository.findByIdForUpdate(roomId)
                    .orElseThrow(() -> new BusinessException(PropertyErrorCode.ROOM_NOT_FOUND));
            room.setStatus(RoomStatus.VACANT_DIRTY);
            housekeepingService.autoCreateCheckoutTask(roomId);
        }

        booking.setStatus(BookingStatus.CHECKED_OUT);
        booking.setActualCheckOutDate(LocalDate.now(CheckInPolicy.ZONE));
        Booking updatedBooking = bookingRepository.save(booking);

        guestService.incrementTotalStays(booking.getGuestId());

        int totalNights = (int) Math.max(1L, ChronoUnit.DAYS.between(updatedBooking.getCheckInDate(), updatedBooking.getCheckOutDate()));
        List<String> vacatedRoomIds = updatedBooking.getItems().stream()
                .map(BookingItem::getRoomId)
                .filter(Objects::nonNull)
                .toList();
        sendKafkaEvent(
                BookingKafkaConfig.TOPIC_BOOKING_EVENTS,
                updatedBooking.getId(),
                BookingCheckedOutEvent.builder()
                        .bookingId(updatedBooking.getId())
                        .bookingCode(updatedBooking.getBookingCode())
                        .guestId(updatedBooking.getGuestId())
                        .totalNights(totalNights)
                        .finalTotalAmount(updatedBooking.getTotalAmount())
                        .vacatedRoomIds(vacatedRoomIds)
                        .build()
        );

        return enrichBookingDetail(updatedBooking);
    }

    @Override
    @Transactional
    public void prepareCheckoutForSettlement(String bookingId, Map<String, Map<String, Integer>> minibarByRoom) {
        prepareCheckout(lockBookingForCheckout(bookingId), minibarByRoom);
    }

    private Booking lockBookingForCheckout(String bookingId) {
        return bookingRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new BusinessException(BookingErrorCode.BOOKING_NOT_FOUND));
    }

    private List<String> prepareCheckout(Booking booking, Map<String, Map<String, Integer>> minibarByRoom) {
        stateValidator.validateTransition(booking.getStatus(), BookingStatus.CHECKED_OUT);
        List<String> roomIds = booking.getItems().stream().filter(item -> !item.isDeleted())
                .map(BookingItem::getRoomId).distinct().toList();
        if (minibarByRoom != null) {
            housekeepingService.recordGuestMinibar(booking, roomIds, minibarByRoom);
        } else {
            // Giao dịch VNPAY đã ghi phí khi tạo liên kết hoặc đã đối chiếu trước đó.
            housekeepingService.requireMinibarPosted(booking.getId(), roomIds);
        }
        return roomIds;
    }

    // =========================================================================
    // 6. HỦY ĐƠN & NO-SHOW
    // =========================================================================

    @Override
    @Transactional
    public BookingDetailResponse cancelBooking(String bookingId, BookingCancelRequest request) {
        log.info("[BookingService] Hủy đơn đặt phòng ID: {}", bookingId);

        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new BusinessException(BookingErrorCode.BOOKING_NOT_FOUND));
        stateValidator.validateTransition(booking.getStatus(), BookingStatus.CANCELLED);
        CheckInPolicy.requireOpen(booking.getCheckInDate(), booking.getExpectedCheckInTime());
        Instant cancelledAt = Instant.now();
        BigDecimal refundedToWallet = refundCancellation(booking, request, cancelledAt);

        booking.setStatus(BookingStatus.CANCELLED);
        booking.setCancelReason(request.getReason());
        booking.setCancelledAt(cancelledAt);

        Booking updatedBooking = bookingRepository.save(booking);
        sendKafkaEvent(
                BookingKafkaConfig.TOPIC_BOOKING_EVENTS,
                updatedBooking.getId(),
                BookingCancelledEvent.builder()
                        .bookingId(updatedBooking.getId())
                        .bookingCode(updatedBooking.getBookingCode())
                        .guestId(updatedBooking.getGuestId())
                        .cancelReason(updatedBooking.getCancelReason())
                        .depositAmount(updatedBooking.getDepositAmount())
                        .build()
        );
        BookingDetailResponse detail = enrichBookingDetail(updatedBooking);
        detail.setRefundedToWalletAmount(refundedToWallet);
        return detail;
    }

    private BigDecimal refundCancellation(Booking booking, BookingCancelRequest request, Instant at) {
        PaymentSummaryProjection summary = paymentRepository.getPaymentSummaryByBookingId(booking.getId());
        BigDecimal paid = summary == null ? BigDecimal.ZERO : summary.getGrossPaid().subtract(summary.getTotalRefunded());
        BigDecimal refund = CancellationPolicy.refundable(booking, paid, at);
        if (request.getExpectedRefund() != null && refund.compareTo(request.getExpectedRefund()) != 0) {
            throw new BusinessException(com.hotelhub.common.exception.CommonErrorCode.INVALID_REQUEST,
                    "Số tiền hoàn đã thay đổi. Vui lòng kiểm tra lại trước khi xác nhận hủy.");
        }
        if (refund.signum() > 0) {
            String note = refund.compareTo(paid) == 0 ? "Hoàn toàn bộ tiền đã thanh toán"
                    : "Hoàn phần còn lại sau khi trừ 30% tiền phòng một đêm";
            walletService.creditRefundForBooking(booking.getGuestId(), booking.getId(), booking.getBookingCode(),
                    refund, note + " · " + request.getReason());
        }
        return refund;
    }

    @Override
    @Transactional
    public BookingDetailResponse markNoShow(String bookingId, NoShowRequest request) {
        log.info("[BookingService] Đánh dấu No-Show cho đơn ID: {}", bookingId);

        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new BusinessException(BookingErrorCode.BOOKING_NOT_FOUND));
        stateValidator.validateTransition(booking.getStatus(), BookingStatus.NO_SHOW);

        if (!CheckInPolicy.expired(booking, Instant.now())) {
            throw new BusinessException(com.hotelhub.common.exception.CommonErrorCode.INVALID_REQUEST,
                    "Chưa hết thời gian giữ phòng cho khách.");
        }
        booking.setStatus(BookingStatus.NO_SHOW);
        booking.setCancelledAt(Instant.now());
        booking.setCancelReason(CheckInPolicy.EXPIRED);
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

    // =========================================================================
    // 7. TRUY VẤN & TRA CỨU PHÒNG TRỐNG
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

        Page<Booking> page = bookingRepository.searchBookings(keyword, status, checkInFrom, checkInTo, pageable);
        List<BookingResponse> responses = page.getContent().stream()
                .map(bookingMapper::toResponse)
                .toList();

        enrichBookingListResponses(responses);
        return PageResponse.from(new PageImpl<>(responses, pageable, page.getTotalElements()));
    }

    @Override
    public List<RoomAvailabilityResponse> checkAvailability(LocalDate checkInDate, LocalDate checkOutDate, String roomCategoryId) {
        String cleanCategoryId = (roomCategoryId != null && !roomCategoryId.isBlank()) ? roomCategoryId.trim() : null;
        List<RoomType> roomTypes = (cleanCategoryId == null)
                ? roomTypeRepository.findAllByActiveTrueAndDeletedFalse()
                : roomTypeRepository.findActiveByCategory(cleanCategoryId);

        if (roomTypes.isEmpty()) {
            return List.of();
        }

        // Batch-load toàn bộ phòng vật lý hoạt động (trừ bảo trì) & danh sách phòng bị trùng lịch trong 2 câu SQL duy nhất
        List<String> roomTypeIds = roomTypes.stream().map(RoomType::getId).toList();
        List<Room> allActiveRooms = roomRepository.findActiveRoomsByRoomTypeIdsAndStatusNot(
                roomTypeIds, RoomStatus.MAINTENANCE);
        Map<String, List<Room>> roomsByTypeId = allActiveRooms.stream()
                .filter(r -> r.getRoomType() != null)
                .collect(Collectors.groupingBy(
                        r -> r.getRoomType().getId(),
                        LinkedHashMap::new,
                        Collectors.toList()
                ));

        List<String> allRoomIds = allActiveRooms.stream().map(Room::getId).toList();
        Set<String> conflictingRoomIds = allRoomIds.isEmpty()
                ? Set.of()
                : new HashSet<>(bookingItemRepository.findConflictingRoomIds(
                        allRoomIds, HOLD_STATUSES, checkInDate, checkOutDate));

        List<RoomAvailabilityResponse> results = new ArrayList<>();

        for (RoomType rt : roomTypes) {
            List<Room> physicalRooms = roomsByTypeId.getOrDefault(rt.getId(), List.of());
            long totalPhysical = physicalRooms.size();
            long bookedCount = bookingItemRepository.countBookedRoomsByRoomTypeAndDateRange(
                    rt.getId(), HOLD_STATUSES, checkInDate, checkOutDate);

            long available = Math.max(0, totalPhysical - bookedCount);
            RoomCategory category = rt.getRoomCategory();

            List<RoomAvailabilityResponse.AvailableRoomOption> roomOptions = physicalRooms.stream()
                    .map(room -> buildAvailableRoomOption(room, rt, available > 0 && !conflictingRoomIds.contains(room.getId())))
                    .toList();

            results.add(RoomAvailabilityResponse.builder()
                    .roomTypeId(rt.getId())
                    .roomTypeName(rt.getName())
                    .roomTypeCode(rt.getCode())
                    .lodgingKind(rt.getLodgingKind())
                    .bedroomCount(rt.getBedroomCount())
                    .roomCategoryId(category != null ? category.getId() : null)
                    .roomCategoryCode(category != null ? category.getCode() : null)
                    .roomCategoryName(category != null ? category.getName() : null)
                    .tierLevel(category != null ? category.getTierLevel() : null)
                    .bedConfiguration(rt.getBedConfiguration())
                    .viewType(rt.getViewType())
                    .basePrice(rt.getBasePrice())
                    .maxOccupancy(rt.getMaxOccupancy())
                    .extraAdultsAllowed(rt.getExtraAdultsAllowed())
                    .extraChildrenAllowed(rt.getExtraChildrenAllowed())
                    .sizeM2(rt.getSizeM2())
                    .coverImageUrl(rt.getCoverImageUrl())
                    .galleryImages(rt.getGalleryImages() != null ? new ArrayList<>(rt.getGalleryImages()) : List.of())
                    .description(rt.getDescription())
                    .amenities(rt.getAmenities() != null ? new LinkedHashSet<>(rt.getAmenities()) : Set.of())
                    .totalRoomsCount((int) totalPhysical)
                    .availableRoomsCount((int) available)
                    .availableRooms(roomOptions)
                    .build());
        }

        // Sắp xếp theo bậc Hạng phòng -> giá tăng dần
        results.sort(Comparator
                .comparing((RoomAvailabilityResponse r) -> r.getTierLevel() != null ? r.getTierLevel() : Integer.MAX_VALUE)
                .thenComparing(RoomAvailabilityResponse::getBasePrice, Comparator.nullsLast(Comparator.naturalOrder())));

        return results;
    }

    private RoomAvailabilityResponse.AvailableRoomOption buildAvailableRoomOption(
            Room room,
            RoomType rt,
            boolean isAvailable
    ) {
        RoomViewType effectiveView = room.getViewType() != null ? room.getViewType() : rt.getViewType();
        String roomCover = (room.getCoverImageUrl() != null && !room.getCoverImageUrl().isBlank())
                ? room.getCoverImageUrl().trim()
                : null;
        List<String> roomGallery = room.getGalleryImages() != null
                ? room.getGalleryImages().stream().filter(Objects::nonNull).map(String::trim).filter(s -> !s.isBlank()).toList()
                : List.of();
        boolean hasCustomImages = roomCover != null || !roomGallery.isEmpty();

        String effectiveCover = roomCover != null ? roomCover : rt.getCoverImageUrl();
        LinkedHashSet<String> mergedGallery = new LinkedHashSet<>();
        if (hasCustomImages) {
            if (roomCover != null) mergedGallery.add(roomCover);
            mergedGallery.addAll(roomGallery);
        } else {
            if (rt.getCoverImageUrl() != null && !rt.getCoverImageUrl().isBlank()) {
                mergedGallery.add(rt.getCoverImageUrl().trim());
            }
            if (rt.getGalleryImages() != null) {
                rt.getGalleryImages().stream()
                        .filter(Objects::nonNull)
                        .map(String::trim)
                        .filter(s -> !s.isBlank())
                        .forEach(mergedGallery::add);
            }
        }

        return RoomAvailabilityResponse.AvailableRoomOption.builder()
                .roomId(room.getId())
                .roomNumber(room.getRoomNumber())
                .zoneName(room.getResortZone() != null ? room.getResortZone().getName() : null)
                .floor(room.getFloor())
                .viewType(effectiveView)
                .coverImageUrl(effectiveCover)
                .galleryImages(new ArrayList<>(mergedGallery))
                .hasCustomImages(hasCustomImages)
                .available(isAvailable)
                .build();
    }

    // =========================================================================
    // HELPER METHODS
    // =========================================================================

    private Guest requireLinkedGuest(String userId) {
        return guestRepository.findByUserIdAndDeletedFalse(userId)
                .orElseThrow(() -> new BusinessException(BookingErrorCode.BOOKING_NOT_FOUND));
    }

    private Booking findBookingWithItems(String id) {
        return bookingRepository.findByIdWithItems(id)
                .orElseThrow(() -> new BusinessException(BookingErrorCode.BOOKING_NOT_FOUND));
    }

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

        BigDecimal paid = paymentRepository.sumNetPaidAmountByBookingId(booking.getId());
        response.setPaidAmount(paid != null ? paid : BigDecimal.ZERO);
        response.setLateCancellationFee(CancellationPolicy.lateFee(booking.getItems()));
        if (booking.getStatus() == BookingStatus.CANCELLED || booking.getStatus() == BookingStatus.NO_SHOW) {
            response.setTotalRefunded(paymentRepository.sumRefundedAmountByBookingId(booking.getId()));
        }

        if (response.getItems() != null && !response.getItems().isEmpty()) {
            Set<String> rtIds = response.getItems().stream()
                    .map(BookingItemResponse::getRoomTypeId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            Map<String, RoomType> rtMap = roomTypeRepository.findAllById(rtIds).stream()
                    .collect(Collectors.toMap(RoomType::getId, rt -> rt));

            Set<String> rIds = response.getItems().stream()
                    .map(BookingItemResponse::getRoomId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            Map<String, Room> roomMap = rIds.isEmpty()
                    ? Map.of()
                    : roomRepository.findAllById(rIds).stream().collect(Collectors.toMap(Room::getId, r -> r));

            Map<String, Long> typeNameCounts = new LinkedHashMap<>();
            List<String> roomNumbers = new ArrayList<>();

            for (BookingItemResponse itemResp : response.getItems()) {
                RoomType rt = rtMap.get(itemResp.getRoomTypeId());
                if (rt != null) {
                    itemResp.setRoomTypeName(rt.getName());
                    itemResp.setBedConfiguration(rt.getBedConfiguration());
                    if (rt.getRoomCategory() != null) {
                        itemResp.setRoomCategoryName(rt.getRoomCategory().getName());
                    }
                    typeNameCounts.merge(rt.getName(), 1L, Long::sum);
                }
                if (itemResp.getRoomId() != null) {
                    Room r = roomMap.get(itemResp.getRoomId());
                    if (r != null) {
                        itemResp.setRoomNumber(r.getRoomNumber());
                        itemResp.setRoomFloor(r.getFloor());
                        itemResp.setRoomViewType(
                                r.getViewType() != null ? r.getViewType() : (rt != null ? rt.getViewType() : null)
                        );
                        roomNumbers.add(r.getRoomNumber());
                    }
                }
            }

            response.setRoomTypeName(formatRoomTypeSummary(typeNameCounts));
            if (!roomNumbers.isEmpty()) {
                response.setRoomNumber(String.join(", ", roomNumbers));
            }
        }
        return response;
    }

    private void enrichBookingListResponses(List<BookingResponse> responses) {
        if (responses.isEmpty()) {
            return;
        }
        Set<String> guestIds = responses.stream().map(BookingResponse::getGuestId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<String, Guest> guestMap = guestRepository.findAllById(guestIds).stream()
                .collect(Collectors.toMap(Guest::getId, g -> g));

        List<String> bookingIds = responses.stream().map(BookingResponse::getBookingId).toList();
        List<BookingItem> allItems = bookingItemRepository.findAllByBookingIdInAndDeletedFalse(bookingIds);
        Map<String, List<BookingItem>> itemsByBooking = allItems.stream()
                .collect(Collectors.groupingBy(bi -> bi.getBooking().getId()));

        Set<String> rtIds = allItems.stream().map(BookingItem::getRoomTypeId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<String, RoomType> rtMap = rtIds.isEmpty()
                ? Map.of()
                : roomTypeRepository.findAllById(rtIds).stream().collect(Collectors.toMap(RoomType::getId, rt -> rt));

        Set<String> roomIds = allItems.stream().map(BookingItem::getRoomId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<String, Room> roomMap = roomIds.isEmpty()
                ? Map.of()
                : roomRepository.findAllById(roomIds).stream().collect(Collectors.toMap(Room::getId, r -> r));

        // Batch-load tổng tiền thực thu cho toàn bộ trang (1 SQL query thay vì 20 queries/trang)
        Map<String, BigDecimal> paidAmountMap = new HashMap<>();
        for (Object[] row : paymentRepository.sumNetPaidByBookingIds(bookingIds)) {
            if (row[0] != null) {
                paidAmountMap.put((String) row[0], row[1] != null ? (BigDecimal) row[1] : BigDecimal.ZERO);
            }
        }

        for (BookingResponse resp : responses) {
            Guest g = guestMap.get(resp.getGuestId());
            if (g != null) {
                resp.setGuestName(g.getFullName());
                resp.setGuestPhone(g.getPhoneNumber());
            }

            List<BookingItem> bItems = itemsByBooking.getOrDefault(resp.getBookingId(), List.of());
            resp.setTotalRooms(bItems.size());
            resp.setLateCancellationFee(CancellationPolicy.lateFee(bItems));

            Map<String, Long> typeNameCounts = new LinkedHashMap<>();
            List<String> assignedNumbers = new ArrayList<>();
            for (BookingItem bi : bItems) {
                RoomType rt = rtMap.get(bi.getRoomTypeId());
                if (rt != null) {
                    typeNameCounts.merge(rt.getName(), 1L, Long::sum);
                }
                if (bi.getRoomId() != null) {
                    Room r = roomMap.get(bi.getRoomId());
                    if (r != null) {
                        assignedNumbers.add(r.getRoomNumber());
                    }
                }
            }
            resp.setRoomTypeName(formatRoomTypeSummary(typeNameCounts));
            if (!assignedNumbers.isEmpty()) {
                resp.setRoomNumber(String.join(", ", assignedNumbers));
            }
            resp.setPaidAmount(paidAmountMap.getOrDefault(resp.getBookingId(), BigDecimal.ZERO));
        }
    }

    private String formatRoomTypeSummary(Map<String, Long> typeNameCounts) {
        if (typeNameCounts.isEmpty()) {
            return null;
        }
        return typeNameCounts.entrySet().stream()
                .map(e -> e.getValue() > 1 ? e.getKey() + " (x" + e.getValue() + ")" : e.getKey())
                .collect(Collectors.joining(", "));
    }

    private void sendKafkaEvent(String topic, String key, Object event) {
        if (event == null) {
            return;
        }
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatchKafkaEvent(topic, key, event);
                }
            });
        } else {
            dispatchKafkaEvent(topic, key, event);
        }
    }

    private void dispatchKafkaEvent(String topic, String key, Object event) {
        try {
            if (kafkaTemplate != null) {
                kafkaTemplate.send(topic, key, event);
            }
        } catch (Exception e) {
            log.error("[BookingService] Lỗi gửi sự kiện Kafka {}: {}", event.getClass().getSimpleName(), e.getMessage());
        }
    }
}
