package com.hotelhub.billing.service;

import com.hotelhub.billing.domain.BookingCharge;
import com.hotelhub.billing.domain.Payment;
import com.hotelhub.billing.dto.request.AddChargeRequest;
import com.hotelhub.billing.dto.request.DepositPaymentRequest;
import com.hotelhub.billing.dto.request.PaymentCreateRequest;
import com.hotelhub.billing.dto.request.RefundRequest;
import com.hotelhub.billing.dto.response.BillSummaryResponse;
import com.hotelhub.billing.dto.response.ChargeResponse;
import com.hotelhub.billing.dto.response.PaymentResponse;
import com.hotelhub.billing.enums.ChargeType;
import com.hotelhub.billing.enums.PaymentMethod;
import com.hotelhub.billing.enums.PaymentStatus;
import com.hotelhub.billing.enums.PaymentType;
import com.hotelhub.billing.exception.BillingErrorCode;
import com.hotelhub.billing.mapper.BillingMapper;
import com.hotelhub.billing.repository.BookingChargeRepository;
import com.hotelhub.billing.repository.PaymentRepository;
import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.BookingItem;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.exception.BookingErrorCode;
import com.hotelhub.booking.repository.BookingItemRepository;
import com.hotelhub.booking.repository.BookingRepository;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.guest.domain.Guest;
import com.hotelhub.guest.repository.GuestRepository;
import com.hotelhub.property.domain.Room;
import com.hotelhub.property.domain.RoomType;
import com.hotelhub.property.repository.RoomRepository;
import com.hotelhub.property.repository.RoomTypeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.RedissonMultiLock;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BillingServiceImpl implements BillingService {

    private final BillingMapper billingMapper;
    private final BookingRepository bookingRepository;
    private final BookingChargeRepository bookingChargeRepository;
    private final PaymentRepository paymentRepository;
    private final GuestRepository guestRepository;
    private final RoomRepository roomRepository;
    private final RoomTypeRepository roomTypeRepository;
    private final RedissonClient redissonClient;
    private final BookingItemRepository bookingItemRepository;

    @Override
    @Transactional
    public void initializeBookingBilling(Booking booking) {
        log.info("[BillingService] Khởi tạo hóa đơn và tiền cọc cho đơn: {}", booking.getBookingCode());
        ensureRoomChargeAndDeposit(booking);
    }

    @Override
    @Transactional
    public ChargeResponse addCharge(AddChargeRequest request) {
        log.info("[BillingService] Thêm phụ phí cho đơn booking: {}, Loại: {}", request.getBookingCode(), request.getChargeType());

        Booking booking = bookingRepository.findByBookingCodeAndDeletedFalse(request.getBookingCode())
                .orElseThrow(() -> new BusinessException(BillingErrorCode.BOOKING_NOT_FOUND));

        if (booking.getStatus() == BookingStatus.CHECKED_OUT || booking.getStatus() == BookingStatus.CANCELLED) {
            throw new BusinessException(BillingErrorCode.CANNOT_ADD_CHARGE_TO_COMPLETED_BOOKING);
        }

        // Đảm bảo tiền phòng gốc đã được ghi nhận vào hóa đơn
        ensureRoomChargeAndDeposit(booking);

        // Quy tắc Lễ tân: Nếu hóa đơn đã được thanh toán đủ (tất toán xong), không được phép thêm phụ phí
        BigDecimal totalCharges = bookingChargeRepository.sumAmountByBookingId(booking.getId());
        BigDecimal totalPaid = paymentRepository.sumPaidAmountByBookingId(booking.getId());
        if (totalCharges.compareTo(BigDecimal.ZERO) > 0 && totalPaid.compareTo(totalCharges) >= 0) {
            log.warn("[BillingService] Đơn {} đã tất toán hoàn tất, từ chối thêm phụ phí!", booking.getBookingCode());
            throw new BusinessException(BillingErrorCode.CANNOT_ADD_CHARGE_TO_SETTLED_BOOKING);
        }

        int quantity = (request.getQuantity() != null && request.getQuantity() > 0) ? request.getQuantity() : 1;
        BigDecimal unitPrice = request.getUnitPrice() != null ? request.getUnitPrice() : BigDecimal.ZERO;
        BigDecimal amount = unitPrice.multiply(BigDecimal.valueOf(quantity));

        BookingCharge charge = new BookingCharge();
        charge.setBookingId(booking.getId());
        charge.setChargeType(request.getChargeType());
        charge.setDescription(request.getDescription());
        charge.setUnitPrice(unitPrice);
        charge.setQuantity(quantity);
        charge.setAmount(amount);

        BookingCharge savedCharge = bookingChargeRepository.save(charge);
        return billingMapper.toChargeResponse(savedCharge);
    }

    @Override
    @Transactional
    public PaymentResponse processPayment(PaymentCreateRequest request) {
        log.info("[BillingService] Thực hiện thanh toán cho đơn: {}, Số tiền: {}", request.getBookingCode(), request.getAmount());

        Booking booking = bookingRepository.findByBookingCodeAndDeletedFalse(request.getBookingCode())
                .orElseThrow(() -> new BusinessException(BillingErrorCode.BOOKING_NOT_FOUND));

        if (booking.getStatus() == BookingStatus.CANCELLED) {
            throw new BusinessException(BillingErrorCode.CANNOT_ADD_CHARGE_TO_COMPLETED_BOOKING);
        }

        if (request.getAmount() == null || request.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(BillingErrorCode.PAYMENT_AMOUNT_INVALID);
        }

        ensureRoomChargeAndDeposit(booking);

        BigDecimal totalCharges = bookingChargeRepository.sumAmountByBookingId(booking.getId());
        BigDecimal totalPaid = paymentRepository.sumPaidAmountByBookingId(booking.getId());
        BigDecimal balance = totalCharges.subtract(totalPaid);

        if (balance.compareTo(BigDecimal.ZERO) <= 0) {
            log.warn("[BillingService] Đơn {} đã tất toán xong, không còn dư nợ!", booking.getBookingCode());
            throw new BusinessException(BillingErrorCode.BILL_ALREADY_SETTLED);
        }

        String paymentCode = "PAY-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        PaymentType type = request.getPaymentType() != null ? request.getPaymentType() : PaymentType.SETTLEMENT;

        Payment payment = new Payment();
        payment.setBookingId(booking.getId());
        payment.setPaymentCode(paymentCode);
        payment.setAmount(request.getAmount());
        payment.setPaymentMethod(request.getPaymentMethod());
        payment.setPaymentType(type);
        payment.setPaymentStatus(PaymentStatus.COMPLETED);
        payment.setNote(request.getNote());

        Payment savedPayment = paymentRepository.save(payment);
        return billingMapper.toPaymentResponse(savedPayment);
    }

    @Override
    @Transactional(readOnly = true)
    public BillSummaryResponse getBillSummary(String bookingCode) {
        log.info("[BillingService] Lấy bảng kê hóa đơn chi tiết cho đơn: {}", bookingCode);

        // BƯỚC 1: Tìm Booking kèm danh sách Items (Đã có sẵn EntityGraph chống LazyInitException)
        Booking booking = bookingRepository.findByBookingCodeAndDeletedFalse(bookingCode)
                .orElseThrow(() -> new BusinessException(BillingErrorCode.BOOKING_NOT_FOUND));

        String bookingId = booking.getId();
        ensureRoomChargeAndDeposit(booking);

        // BƯỚC 2: Lấy danh sách các khoản phí và thanh toán
        List<BookingCharge> charges = bookingChargeRepository.findByBookingIdAndDeletedFalse(bookingId);
        List<Payment> payments = paymentRepository.findByBookingIdAndDeletedFalse(bookingId);

        BigDecimal totalCharges = bookingChargeRepository.sumAmountByBookingId(bookingId);
        BigDecimal totalPaid = paymentRepository.sumPaidAmountByBookingId(bookingId);
        BigDecimal balance = totalCharges.subtract(totalPaid);
        boolean settled = totalCharges.compareTo(BigDecimal.ZERO) > 0 && balance.compareTo(BigDecimal.ZERO) <= 0;

        List<ChargeResponse> chargeResponses = charges.stream()
                .map(billingMapper::toChargeResponse)
                .toList();

        List<PaymentResponse> paymentResponses = payments.stream()
                .map(billingMapper::toPaymentResponse)
                .toList();

        // BƯỚC 3: Tra cứu thông tin Khách hàng (Họ tên, SĐT, Email)
        String guestName = "N/A";
        String guestPhone = "N/A";
        String guestEmail = "N/A";

        if (booking.getGuestId() != null) {
            Guest guest = guestRepository.findByIdAndDeletedFalse(booking.getGuestId()).orElse(null);
            if (guest != null) {
                guestName = guest.getFullName();
                guestPhone = guest.getPhoneNumber();
                guestEmail = guest.getEmail();
            }
        }

        // BƯỚC 4: Tra cứu thông tin Hạng phòng & Số phòng vật lý
        // 4.1. Lấy danh sách tên hạng phòng (VD: "Deluxe King (DLX)" hoặc "Deluxe, Superior")
        String roomTypeNames = "N/A";
        if (booking.getItems() != null && !booking.getItems().isEmpty()) {
            roomTypeNames = booking.getItems().stream()
                    .map(BookingItem::getRoomTypeId)
                    .filter(Objects::nonNull)
                    .map(rtId -> roomTypeRepository.findByIdAndDeletedFalse(rtId)
                            .map(RoomType::getName)
                            .orElse(null))
                    .filter(Objects::nonNull)
                    .distinct()
                    .collect(Collectors.joining(", "));
        }

        // 4.2. Lấy danh sách số phòng vật lý (Xử lý cả đơn 1 phòng và đơn nhiều phòng)
        String roomNumberDisplay = "Chưa nhận phòng";
        if (booking.getItems() != null && !booking.getItems().isEmpty()) {
            List<String> roomNumbers = booking.getItems().stream()
                    .map(BookingItem::getRoomId)
                    .filter(Objects::nonNull)
                    .map(roomId -> roomRepository.findByIdAndDeletedFalse(roomId)
                            .map(Room::getRoomNumber)
                            .orElse(null))
                    .filter(Objects::nonNull)
                    .toList();

            if (!roomNumbers.isEmpty()) {
                roomNumberDisplay = String.join(", ", roomNumbers); // VD: "301" hoặc "301, 302"
            }
        }

        // BƯỚC 5: Tính tổng số đêm lưu trú
        int totalNights = 0;
        if (booking.getCheckInDate() != null && booking.getCheckOutDate() != null) {
            totalNights = (int) ChronoUnit.DAYS.between(booking.getCheckInDate(), booking.getCheckOutDate());
        }

        // BƯỚC 6: Đóng gói và trả về BillSummaryResponse đầy đủ
        return BillSummaryResponse.builder()
                .bookingCode(booking.getBookingCode())
                .bookingStatus(booking.getStatus())
                .guestName(guestName)
                .guestPhone(guestPhone)
                .guestEmail(guestEmail)
                .roomNumber(roomNumberDisplay)
                .roomTypeName(roomTypeNames)
                .checkInDate(booking.getCheckInDate())
                .checkOutDate(booking.getCheckOutDate())
                .totalNights(totalNights)
                .charges(chargeResponses)
                .payments(paymentResponses)
                .totalCharges(totalCharges)
                .totalPaid(totalPaid)
                .balance(balance)
                .settled(settled)
                .build();
    }

    @Override
    public boolean isBookingSettled(String bookingId) {
        Booking booking = bookingRepository.findByIdAndDeletedFalse(bookingId)
                .orElse(null);
        if (booking == null) {
            return false;
        }

        ensureRoomChargeAndDeposit(booking);

        BigDecimal totalCharges = bookingChargeRepository.sumAmountByBookingId(bookingId);
        BigDecimal totalPaid = paymentRepository.sumPaidAmountByBookingId(bookingId);

        // Hóa đơn được coi là đã tất toán khi tổng tiền phát sinh > 0 và số tiền đã thanh toán >= tổng tiền
        return totalCharges.compareTo(BigDecimal.ZERO) > 0 && totalPaid.compareTo(totalCharges) >= 0;
    }

    @Override
    public PaymentResponse payDeposit(DepositPaymentRequest request) {
        log.info("[BillingService] Nhận yêu cầu thanh toán cọc cho đơn: {}", request.getBookingCode());

        Booking booking = bookingRepository.findByBookingCodeAndDeletedFalse(request.getBookingCode())
                .orElseThrow(() -> new BusinessException(BillingErrorCode.BOOKING_NOT_FOUND));

        if (booking.getStatus() != BookingStatus.PENDING)
        {
            throw new BusinessException(BillingErrorCode.CANNOT_ADD_CHARGE_TO_COMPLETED_BOOKING);
        }

        List<String> sortedRoomTypeIds = booking.getItems().stream()
                .map(BookingItem::getRoomTypeId)
                .sorted()
                .toList();

        List<RLock> lockList = sortedRoomTypeIds.stream()
                .map(id -> redissonClient.getLock("lock:roomtype:" + id))
                .toList();

        RedissonMultiLock multiLock = new RedissonMultiLock(lockList.toArray(new RLock[0]));

        try
        {
            boolean acquired = multiLock.tryLock(5, 10, TimeUnit.SECONDS);
            if (!acquired)
            {
                log.warn("[BillingService] Tranh chấp phòng! Không thể lấy khóa phân tán cho đơn: {}", booking.getBookingCode());
                throw new BusinessException(BookingErrorCode.BOOKING_CONCURRENT_LOCK_FAILED);
            }
            return executePayDepositInsideTransaction(booking, request);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new BusinessException(BookingErrorCode.BOOKING_CONCURRENT_LOCK_FAILED);
        }
        finally
        {
            if (multiLock.isHeldByCurrentThread())
            {
                multiLock.unlock();
            }
        }

    }

    @Transactional
    public PaymentResponse executePayDepositInsideTransaction(Booking booking, DepositPaymentRequest request)
    {
        List<BookingStatus> confirmedStatus = List.of(BookingStatus.CONFIRMED, BookingStatus.CHECKED_IN);

        for (BookingItem item : booking.getItems())
        {
            long totalPhysical = roomRepository
                    .countByRoomTypeIdAndActiveTrueAndDeletedFalse(item.getRoomTypeId());
            long bookedCount = bookingItemRepository
                    .countBookedRoomsByRoomTypeAndDateRange(item.getRoomTypeId(), confirmedStatus, booking.getCheckInDate(), booking.getCheckOutDate());

            if (totalPhysical - bookedCount <= 0)
            {
                log.warn("[BillingService] Hết phòng cho đơn {}. Phòng đã bị khách khác cọc trước!", booking.getBookingCode());

                booking.setStatus(BookingStatus.CANCELLED);
                booking.setCancelReason("Phòng đã hết do khách khác hoàn tất thanh toán trước");
                bookingRepository.save(booking);
                throw new BusinessException(BookingErrorCode.ROOM_NOT_AVAILABLE,
                        "Rất tiếc! Phòng vừa được thanh toán bởi khách hàng khác. Vui lòng chọn ngày hoặc hạng phòng khác!");
            }
        }

        String paymentCode = "DEP-" + UUID.randomUUID().toString().substring(0,8).toUpperCase();

        Payment payment = new Payment();
        payment.setBookingId(booking.getId());
        payment.setPaymentCode(paymentCode);
        payment.setAmount(request.getAmount());
        payment.setPaymentMethod(request.getPaymentMethod());
        payment.setPaymentType(PaymentType.DEPOSIT);
        payment.setPaymentStatus(PaymentStatus.COMPLETED);
        payment.setNote(request.getNote() != null ? request.getNote() : "Thanh toán cọc giữ chỗ trực tuyến");

        Payment savedPayment = paymentRepository.save(payment);

        booking.setStatus(BookingStatus.CONFIRMED);
        BigDecimal currentDeposit = booking.getDepositAmount() != null ? booking.getDepositAmount() : BigDecimal.ZERO;
        booking.setDepositAmount(currentDeposit.add(request.getAmount()));
        bookingRepository.save(booking);

        log.info("✅ [BillingService] Đã cọc thành công cho đơn {}! Trạng thái -> CONFIRMED", booking.getBookingCode());
        return billingMapper.toPaymentResponse(savedPayment);
    }

    @Override
    @Transactional
    public PaymentResponse processRefund(RefundRequest request) {
        // BƯỚC 1: Tìm Booking
        Booking booking = bookingRepository.findByBookingCodeAndDeletedFalse(request.getBookingCode())
                .orElseThrow(() -> new BusinessException(BillingErrorCode.BOOKING_NOT_FOUND));

        // BƯỚC 2: Kiểm tra trạng thái Booking
        // Không thể hoàn tiền nếu khách đang ở trong phòng (CHECKED_IN) hoặc đã trả phòng (CHECKED_OUT)
        if (booking.getStatus() == BookingStatus.CHECKED_IN || booking.getStatus() == BookingStatus.CHECKED_OUT) {
            throw new BusinessException(BillingErrorCode.CANNOT_ADD_CHARGE_TO_COMPLETED_BOOKING,
                    "Không thể hoàn cọc cho đơn đang lưu trú hoặc đã trả phòng");
        }

        // BƯỚC 3: Kiểm tra tài chính (Tính tổng tiền khách đã thực nộp)
        BigDecimal totalPaid = paymentRepository.sumPaidAmountByBookingId(booking.getId());
        if (totalPaid == null || totalPaid.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(BillingErrorCode.PAYMENT_AMOUNT_INVALID,
                    "Đơn này chưa từng ghi nhận khoản thanh toán/tiền cọc nào để hoàn!");
        }

        // BƯỚC 4: Kiểm tra số tiền hoàn không vượt quá số tiền đã thu
        if (request.getRefundAmount().compareTo(totalPaid) > 0) {
            throw new BusinessException(BillingErrorCode.PAYMENT_AMOUNT_INVALID,
                    "Số tiền hoàn (" + request.getRefundAmount() + ") không được vượt quá số tiền đã thu (" + totalPaid + ")");
        }

        // BƯỚC 5: Tạo giao dịch hoàn tiền REFUND
        Payment refundPayment = new Payment();
        refundPayment.setBookingId(booking.getId());
        refundPayment.setPaymentCode("REF-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        refundPayment.setAmount(request.getRefundAmount());
        refundPayment.setPaymentMethod(request.getPaymentMethod());
        refundPayment.setPaymentType(PaymentType.REFUND);
        refundPayment.setPaymentStatus(PaymentStatus.COMPLETED);
        refundPayment.setNote("Hoàn tiền cọc: " + request.getReason());

        Payment savedPayment = paymentRepository.save(refundPayment);

        // BƯỚC 6: Nếu đơn chưa CANCELLED thì đánh dấu hủy đơn luôn
        if (booking.getStatus() != BookingStatus.CANCELLED) {
            booking.setStatus(BookingStatus.CANCELLED);
            booking.setCancelReason("Hủy đơn và hoàn cọc: " + request.getReason());
            booking.setCancelledAt(Instant.now());
            bookingRepository.save(booking);
        }

        log.info("[BillingService] Đã hoàn tiền cọc thành công cho đơn {}: {} VNĐ",
                booking.getBookingCode(), request.getRefundAmount());

        return billingMapper.toPaymentResponse(savedPayment);
    }

    /**
     * Đồng bộ đảm bảo Tiền phòng gốc và Tiền cọc luôn hiện diện trong sổ phụ hóa đơn (Billing Ledger).
     */
    private void ensureRoomChargeAndDeposit(Booking booking) {
        String bookingId = booking.getId();

        // 1. Đồng bộ Tiền phòng (ROOM_CHARGE)
        List<BookingCharge> existingRoomCharges = bookingChargeRepository
                .findByBookingIdAndChargeTypeAndDeletedFalse(bookingId, ChargeType.ROOM_CHARGE);
        if (existingRoomCharges.isEmpty() && booking.getTotalAmount() != null && booking.getTotalAmount().compareTo(BigDecimal.ZERO) > 0) {
            BookingCharge roomCharge = new BookingCharge();
            roomCharge.setBookingId(bookingId);
            roomCharge.setChargeType(ChargeType.ROOM_CHARGE);
            roomCharge.setDescription("Tiền phòng tiêu chuẩn");
            roomCharge.setUnitPrice(booking.getTotalAmount());
            roomCharge.setQuantity(1);
            roomCharge.setAmount(booking.getTotalAmount());
            bookingChargeRepository.save(roomCharge);
        }

        // 2. Đồng bộ Tiền đặt cọc (DEPOSIT)
        if (booking.getDepositAmount() != null && booking.getDepositAmount().compareTo(BigDecimal.ZERO) > 0) {
            List<Payment> existingPayments = paymentRepository.findByBookingIdAndDeletedFalse(bookingId);
            boolean hasDeposit = existingPayments.stream().anyMatch(p -> p.getPaymentType() == PaymentType.DEPOSIT);
            if (!hasDeposit) {
                Payment deposit = new Payment();
                deposit.setBookingId(bookingId);
                deposit.setPaymentCode("DEP-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
                deposit.setAmount(booking.getDepositAmount());
                deposit.setPaymentMethod(PaymentMethod.CASH);
                deposit.setPaymentType(PaymentType.DEPOSIT);
                deposit.setPaymentStatus(PaymentStatus.COMPLETED);
                deposit.setNote("Tiền cọc khi tạo đơn đặt phòng " + booking.getBookingCode());
                paymentRepository.save(deposit);
            }
        }
    }
}
