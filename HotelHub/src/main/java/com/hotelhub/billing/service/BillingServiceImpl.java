package com.hotelhub.billing.service;

import com.hotelhub.billing.constant.BillingConstants;
import com.hotelhub.billing.domain.BookingCharge;
import com.hotelhub.billing.domain.Payment;
import com.hotelhub.billing.dto.request.*;
import com.hotelhub.billing.dto.response.*;
import com.hotelhub.billing.enums.ChargeType;
import com.hotelhub.billing.enums.PaymentMethod;
import com.hotelhub.billing.enums.PaymentStatus;
import com.hotelhub.billing.enums.PaymentType;
import com.hotelhub.billing.exception.BillingErrorCode;
import com.hotelhub.billing.mapper.BillingMapper;
import com.hotelhub.billing.repository.BookingChargeRepository;
import com.hotelhub.billing.repository.PaymentRepository;
import com.hotelhub.billing.repository.PaymentSummaryProjection;
import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.CancellationPolicy;
import com.hotelhub.booking.domain.BookingItem;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.dto.request.CheckOutRequest;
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
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.RedissonMultiLock;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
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
    private final TransactionTemplate transactionTemplate;
    private final VnPayServiceImpl vnPayService;
    private final WalletService walletService;

    @Override
    @Transactional
    public void initializeBookingBilling(Booking booking) {
        log.info("[BillingService] Khởi tạo hóa đơn và tiền cọc cho đơn: {}", booking.getBookingCode());
        ensureRoomCharge(booking);

        // Nếu đơn đã được xác nhận trực tiếp tại quầy kèm tiền cọc > 0, ghi nhận ngay bản ghi Payment để khớp sổ quỹ
        if (booking.getStatus() == BookingStatus.CONFIRMED
                && booking.getDepositAmount() != null
                && booking.getDepositAmount().compareTo(BigDecimal.ZERO) > 0
                && paymentRepository.findByBookingIdAndDeletedFalse(booking.getId()).isEmpty()) {
            Payment depositPayment = new Payment();
            depositPayment.setBookingId(booking.getId());
            depositPayment.setPaymentCode(BillingConstants.PREFIX_DEPOSIT + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
            depositPayment.setAmount(booking.getDepositAmount());
            depositPayment.setPaymentMethod(PaymentMethod.CASH);
            depositPayment.setPaymentType(PaymentType.DEPOSIT);
            depositPayment.setPaymentStatus(PaymentStatus.COMPLETED);
            depositPayment.setNote("Tiền cọc ghi nhận trực tiếp khi tạo đơn tại quầy");
            paymentRepository.save(depositPayment);
        }
    }

    @Override
    @Transactional
    public ChargeResponse addCharge(AddChargeRequest request) {
        log.info("[BillingService] Thêm phụ phí cho đơn booking: {}, Loại: {}", request.getBookingCode(), request.getChargeType());

        Booking booking = bookingRepository.findByBookingCodeForUpdate(request.getBookingCode())
                .orElseThrow(() -> new BusinessException(BillingErrorCode.BOOKING_NOT_FOUND));

        if (booking.getStatus() == BookingStatus.CHECKED_OUT
                || booking.getStatus() == BookingStatus.CANCELLED
                || booking.getStatus() == BookingStatus.NO_SHOW) {
            throw new BusinessException(BillingErrorCode.CANNOT_ADD_CHARGE_TO_COMPLETED_BOOKING);
        }

        // Đảm bảo tiền phòng gốc đã được ghi nhận vào hóa đơn (vẫn cho phép thêm phụ phí Minibar/dịch vụ kể cả khi khách đã trả trước 100% tiền phòng)
        ensureRoomCharge(booking);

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

        Booking booking = bookingRepository.findByBookingCodeForUpdate(request.getBookingCode())
                .orElseThrow(() -> new BusinessException(BillingErrorCode.BOOKING_NOT_FOUND));

        PaymentType type = request.getPaymentType();
        if (type == PaymentType.SETTLEMENT || booking.getStatus() != BookingStatus.PENDING) {
            throw new BusinessException(BillingErrorCode.CHECKOUT_REQUIRED);
        }
        if (type != PaymentType.DEPOSIT && type != PaymentType.FULL_PAYMENT) {
            throw new BusinessException(BillingErrorCode.INVALID_PAYMENT_METHOD,
                    "Chỉ được ghi nhận tiền cọc hoặc thanh toán trước cho đơn chờ xác nhận.");
        }
        rejectTransferOutsideCheckout(request.getPaymentMethod());
        return recordPayment(booking, request);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void settleAtCheckout(Booking booking, CheckOutRequest.Settlement settlement, String note) {
        if (booking.getStatus() != BookingStatus.CHECKED_IN) {
            throw new BusinessException(BillingErrorCode.CHECKOUT_REQUIRED);
        }
        recordPayment(booking, new PaymentCreateRequest(booking.getBookingCode(), settlement.method(),
                settlement.amount(), PaymentType.SETTLEMENT, note));
    }

    private PaymentResponse recordPayment(Booking booking, PaymentCreateRequest request) {
        if (request.getAmount() == null || request.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(BillingErrorCode.PAYMENT_AMOUNT_INVALID);
        }
        // Chặn không cho ghi nhận phương thức VN_PAY tại API thu ngân trực tiếp
        if (request.getPaymentMethod() == PaymentMethod.VN_PAY) {
            throw new BusinessException(BillingErrorCode.INVALID_PAYMENT_METHOD,
                    "Thanh toán qua VNPAY phải thực hiện qua cổng trực tuyến, không thanh toán trực tiếp tại đây!");
        }

        ensureRoomCharge(booking);

        BigDecimal totalCharges = bookingChargeRepository.sumAmountByBookingId(booking.getId());
        BigDecimal netPaid = paymentRepository.sumNetPaidAmountByBookingId(booking.getBookingId());
        BigDecimal balance = totalCharges.subtract(netPaid);

        // 1. Kiểm tra hóa đơn đã thanh toán xong chưa
        if (balance.compareTo(BigDecimal.ZERO) <= 0) {
            log.warn("[BillingService] Đơn {} đã tất toán xong, không còn dư nợ!", booking.getBookingCode());
            throw new BusinessException(BillingErrorCode.BILL_ALREADY_SETTLED);
        }
        // 2. CHỐT CHẶN: Không cho phép thanh toán vượt quá số dư nợ còn lại
        if (request.getAmount().compareTo(balance) > 0) {
            log.warn("[BillingService] Đơn {}: Số tiền thanh toán ({} VNĐ) vượt quá dư nợ còn lại ({} VNĐ)!",
                    booking.getBookingCode(), request.getAmount(), balance);
            throw new BusinessException(BillingErrorCode.PAYMENT_AMOUNT_EXCEEDS_BALANCE,
                    String.format("Số tiền thanh toán (%s VNĐ) vượt quá dư nợ còn lại của hóa đơn (%s VNĐ)!",
                            request.getAmount(), balance));
        }

        PaymentType type = request.getPaymentType();
        if (type == PaymentType.SETTLEMENT && request.getAmount().compareTo(balance) != 0) {
            throw new BusinessException(BookingErrorCode.BOOKING_NOT_SETTLED);
        }
        if (type == PaymentType.SETTLEMENT && paymentRepository.existsPendingVnPaySettlement(
                booking.getId(), Instant.now().minusSeconds(BillingConstants.PAYMENT_TIMEOUT_MINUTES * 60L))) {
            throw new BusinessException(BillingErrorCode.SETTLEMENT_PENDING);
        }
        Payment savedPayment;
        if (request.getPaymentMethod() == PaymentMethod.WALLET) {
            savedPayment = walletService.debitForBooking(
                    booking.getGuestId(),
                    booking.getId(),
                    booking.getBookingCode(),
                    request.getAmount(),
                    type,
                    request.getNote()
            );
        } else {
            String paymentCode = BillingConstants.PREFIX_PAYMENT + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

            Payment payment = new Payment();
            payment.setBookingId(booking.getId());
            payment.setPaymentCode(paymentCode);
            payment.setAmount(request.getAmount());
            payment.setPaymentMethod(request.getPaymentMethod());
            payment.setPaymentType(type);
            payment.setPaymentStatus(PaymentStatus.COMPLETED);
            payment.setNote(request.getNote());

            savedPayment = paymentRepository.save(payment);
        }

        BigDecimal newBalance = balance.subtract(request.getAmount());
        log.info(" [FINANCIAL_AUDIT] ACTION=PAYMENT | BOOKING={} | AMOUNT={} VNĐ | METHOD={} | BALANCE: {} -> {} VNĐ | BY={}",
                booking.getBookingCode(), request.getAmount(), request.getPaymentMethod(), balance, newBalance, savedPayment.getCreatedBy());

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
        ensureRoomCharge(booking);

        // BƯỚC 2: Lấy danh sách các khoản phí và thanh toán
        List<BookingCharge> charges = bookingChargeRepository.findByBookingIdAndDeletedFalse(bookingId);
        List<Payment> payments = paymentRepository.findByBookingIdAndDeletedFalse(bookingId);

        // 1. Tính tổng chi phí phát sinh (tiền phòng + dịch vụ)
        BigDecimal totalCharges = bookingChargeRepository.sumAmountByBookingId(bookingId);

        // 2. Lấy 1 lần duy nhất từ Projection (tiền nạp, hoàn, thực thu ròng)
        PaymentSummaryProjection paymentSummary = paymentRepository.getPaymentSummaryByBookingId(bookingId);
        BigDecimal netPaid = paymentSummary.getNetPaid();
        BigDecimal totalRefunds = paymentSummary.getTotalRefunded();

        // 3. Tính số dư nợ còn lại và kiểm tra tất toán
        BigDecimal balance = totalCharges.subtract(netPaid);
        boolean settled = booking.getStatus() == BookingStatus.CHECKED_OUT
                && totalCharges.signum() > 0 && balance.signum() <= 0;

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
        Instant pendingSince = Instant.now().minusSeconds(BillingConstants.PAYMENT_TIMEOUT_MINUTES * 60L);
        return BillSummaryResponse.builder()
                .pendingVnPaySettlement(payments.stream().anyMatch(p ->
                        p.getPaymentMethod() == PaymentMethod.VN_PAY && p.getPaymentType() == PaymentType.SETTLEMENT
                                && p.getPaymentStatus() == PaymentStatus.PENDING && !p.getCreatedAt().isBefore(pendingSince)))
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
                .totalPaid(netPaid)
                .totalRefunds(totalRefunds)
                .balance(balance)
                .settled(settled)
                .build();
    }

    @Override
    public boolean isBookingPaidInFull(String bookingId) {
        Booking booking = bookingRepository.findByIdAndDeletedFalse(bookingId)
                .orElse(null);
        if (booking == null) {
            return false;
        }

        ensureRoomCharge(booking);

        BigDecimal totalCharges = bookingChargeRepository.sumAmountByBookingId(bookingId);
        BigDecimal netPaid = paymentRepository.sumNetPaidAmountByBookingId(bookingId);

        // Khách có thể đã trả trước toàn bộ tiền phòng.
        return totalCharges.compareTo(BigDecimal.ZERO) > 0 && netPaid.compareTo(totalCharges) >= 0;
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public PaymentResponse payDeposit(DepositPaymentRequest request) {
        rejectTransferOutsideCheckout(request.getPaymentMethod());
        log.info("[BillingService] Nhận yêu cầu thanh toán cọc cho đơn: {}", request.getBookingCode());

        if (request.getPaymentMethod() == PaymentMethod.VN_PAY)
        {
            log.error(" Cố tình ghi nhận cọc VNPay trực tiếp không qua Cổng thanh toán cho đơn: {}", request.getBookingCode());
            throw new BusinessException(BillingErrorCode.INVALID_PAYMENT_METHOD,
                    "Thanh toán qua VNPay bắt buộc phải thực hiện qua Cổng thanh toán trực tuyến!");
        }

        Booking booking = bookingRepository.findByBookingCodeAndDeletedFalse(request.getBookingCode())
                .orElseThrow(() -> new BusinessException(BillingErrorCode.BOOKING_NOT_FOUND));

        if (booking.getStatus() != BookingStatus.PENDING)
        {
            throw new BusinessException(BillingErrorCode.CANNOT_ADD_CHARGE_TO_COMPLETED_BOOKING);
        }

        com.hotelhub.booking.domain.CheckInPolicy.requireOpen(booking.getCheckInDate(), booking.getExpectedCheckInTime());
        // 1. Lấy danh sách hạng phòng DUY NHẤT để khóa phân tán (tránh trùng lặp khóa)
        List<String> sortedRoomTypeIds = booking.getItems().stream()
                .map(BookingItem::getRoomTypeId)
                .distinct()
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

            return transactionTemplate.execute(status -> {
                List<BookingStatus> confirmedStatus = List.of(BookingStatus.CONFIRMED, BookingStatus.CHECKED_IN);

                // GOM NHÓM ĐẾM TỔNG SỐ PHÒNG YÊU CẦU THEO TỪNG HẠNG
                Map<String, Long> requiredRoomsPerType = booking.getItems().stream()
                        .collect(Collectors.groupingBy(BookingItem::getRoomTypeId, Collectors.counting()));

                for (Map.Entry<String, Long> entry : requiredRoomsPerType.entrySet())
                {
                    String roomTypeId = entry.getKey();
                    long requiredCount = entry.getValue();

                    long totalPhysical = roomRepository.countByRoomTypeIdAndActiveTrueAndDeletedFalse(roomTypeId);

                    long bookedCount = bookingItemRepository.countBookedRoomsByRoomTypeAndDateRange(roomTypeId, confirmedStatus, booking.getCheckInDate(), booking.getCheckOutDate());

                    long available = totalPhysical - bookedCount;

                    if (available < requiredCount)
                    {
                        log.warn("[BillingService] Hết phòng! Hạng phòng {} chỉ còn {} phòng trống, nhưng đơn {} yêu cầu {} phòng",
                                roomTypeId, available, booking.getBookingCode(), requiredCount);
                        booking.setStatus(BookingStatus.CANCELLED);
                        booking.setCancelReason("Phòng đã hết do khách khác hoàn tất thanh toán trước");
                        bookingRepository.save(booking);
                        throw new BusinessException(BookingErrorCode.ROOM_NOT_AVAILABLE,
                                "Rất tiếc! Phòng vừa được thanh toán bởi khách hàng khác. Vui lòng chọn ngày hoặc hạng phòng khác!");
                    }
                }

                Payment savedPayment;
                if (request.getPaymentMethod() == PaymentMethod.WALLET) {
                    savedPayment = walletService.debitForBooking(
                            booking.getGuestId(),
                            booking.getId(),
                            booking.getBookingCode(),
                            request.getAmount(),
                            PaymentType.DEPOSIT,
                            request.getNote() != null ? request.getNote() : "Thanh toán cọc giữ chỗ bằng Ví HotelHub"
                    );
                } else {
                    Payment payment = new Payment();
                    payment.setBookingId(booking.getId());
                    payment.setPaymentCode(BillingConstants.PREFIX_DEPOSIT + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
                    payment.setAmount(request.getAmount());
                    payment.setPaymentMethod(request.getPaymentMethod());
                    payment.setPaymentType(PaymentType.DEPOSIT);
                    payment.setPaymentStatus(PaymentStatus.COMPLETED);
                    payment.setNote(request.getNote() != null ? request.getNote() : "Thanh toán cọc giữ chỗ trực tuyến");
                    savedPayment = paymentRepository.save(payment);
                }
                // Bước C: Chốt đơn sang CONFIRMED (không cộng dồn vào depositAmount)
                booking.setStatus(BookingStatus.CONFIRMED);
                bookingRepository.save(booking);
                log.info("[BillingService] Đã cọc thành công cho đơn {}! Trạng thái -> CONFIRMED", booking.getBookingCode());
                return billingMapper.toPaymentResponse(savedPayment);
            });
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

    @Override
    @Transactional
    public PaymentResponse processRefund(RefundRequest request) {
        rejectTransferOutsideCheckout(request.getPaymentMethod());
        Booking booking = bookingRepository.findByBookingCodeForUpdate(request.getBookingCode())
                .orElseThrow(() -> new BusinessException(BillingErrorCode.BOOKING_NOT_FOUND));

        // BƯỚC 2: Kiểm tra trạng thái Booking
        if (booking.getStatus() == BookingStatus.NO_SHOW || (booking.getStatus() == BookingStatus.CONFIRMED
                && com.hotelhub.booking.domain.CheckInPolicy.expired(booking, java.time.Instant.now()))) {
            throw new BusinessException(BillingErrorCode.CANNOT_ADD_CHARGE_TO_COMPLETED_BOOKING,
                    "Không thể hoàn tiền khi khách không nhận phòng đúng hạn.");
        }
        // Không thể hoàn tiền nếu khách đang ở trong phòng (CHECKED_IN) hoặc đã trả phòng (CHECKED_OUT)
        if (booking.getStatus() == BookingStatus.CHECKED_IN || booking.getStatus() == BookingStatus.CHECKED_OUT) {
            throw new BusinessException(BillingErrorCode.CANNOT_ADD_CHARGE_TO_COMPLETED_BOOKING,
                    "Không thể hoàn cọc cho đơn đang lưu trú hoặc đã trả phòng");
        }

        // BƯỚC 3: Kiểm tra tài chính (Tính tổng tiền khách đã thực nộp)
        PaymentSummaryProjection summary = paymentRepository.getPaymentSummaryByBookingId(booking.getId());
        BigDecimal grossPaid = summary.getGrossPaid();         // Tổng tiền khách nạp vào (loại trừ hoàn)
        BigDecimal totalRefunded = summary.getTotalRefunded();             // Thực thu ròng = Gross - Refunded
        if (grossPaid.compareTo(BigDecimal.ZERO) <= 0)
        {
            throw new BusinessException(BillingErrorCode.PAYMENT_AMOUNT_INVALID,
                    "Không thể hoàn tiền cho đơn chưa có giao dịch thanh toán nào");
        }

        Instant cancellationTime = booking.getCancelledAt() != null ? booking.getCancelledAt() : Instant.now();
        BigDecimal maxRefundable = CancellationPolicy.refundable(booking, grossPaid.subtract(totalRefunded), cancellationTime);
        if (maxRefundable.compareTo(BigDecimal.ZERO) <= 0)
        {
            throw new BusinessException(BillingErrorCode.PAYMENT_AMOUNT_INVALID,
                    "Đơn không còn số tiền được hoàn theo chính sách hủy phòng");
        }

        if (paymentRepository.findByBookingIdAndDeletedFalse(booking.getId()).stream()
                .anyMatch(payment -> payment.getPaymentType() == PaymentType.REFUND
                        && payment.getPaymentStatus() == PaymentStatus.PENDING)) {
            throw new BusinessException(BillingErrorCode.PAYMENT_AMOUNT_INVALID,
                    "Đơn đang có yêu cầu hoàn tiền chờ xử lý.");
        }
        if (request.getRefundAmount().compareTo(maxRefundable) > 0)
        {
            throw new BusinessException(BillingErrorCode.PAYMENT_AMOUNT_INVALID,
                    "Số tiền yêu cầu hoàn (" + request.getRefundAmount() +
                            " VNĐ) vượt quá số tiền tối đa có thể hoàn (" + maxRefundable + " VNĐ)");
        }

        // BƯỚC 5: Tạo giao dịch hoàn tiền REFUND (Hoàn vào Ví -> COMPLETED ngay; Tiền mặt -> COMPLETED; VNPAY -> PENDING)
        Payment savedPayment;
        if (request.getPaymentMethod() == PaymentMethod.WALLET) {
            savedPayment = walletService.creditRefundForBooking(
                    booking.getGuestId(),
                    booking.getId(),
                    booking.getBookingCode(),
                    request.getRefundAmount(),
                    request.getReason()
            );
        } else {
            Payment refundPayment = new Payment();
            refundPayment.setBookingId(booking.getId());
            refundPayment.setPaymentCode(BillingConstants.PREFIX_REFUND + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
            refundPayment.setAmount(request.getRefundAmount());
            refundPayment.setPaymentMethod(request.getPaymentMethod());
            refundPayment.setPaymentType(PaymentType.REFUND);
            PaymentStatus refundStatus = (request.getPaymentMethod() == PaymentMethod.CASH)
                    ? PaymentStatus.COMPLETED
                    : PaymentStatus.PENDING;
            refundPayment.setPaymentStatus(refundStatus);
            refundPayment.setNote("Hoàn tiền cọc: " + request.getReason());

            savedPayment = paymentRepository.save(refundPayment);
        }

        // BƯỚC 6: Nếu đơn chưa CANCELLED thì đánh dấu hủy đơn luôn
        if (booking.getStatus() != BookingStatus.CANCELLED) {
            booking.setStatus(BookingStatus.CANCELLED);
            booking.setCancelReason("Hủy đơn và hoàn cọc: " + request.getReason());
            booking.setCancelledAt(cancellationTime);
            bookingRepository.save(booking);
        }

        log.info("[BillingService] Đã hoàn tiền cọc thành công cho đơn {}: {} VNĐ",
                booking.getBookingCode(), request.getRefundAmount());

        return billingMapper.toPaymentResponse(savedPayment);
    }

    @Override
    @Transactional
    public VnPayPaymentUrlResponse createVnPayPaymentUrl(VnPayPaymentUrlRequest request, HttpServletRequest httpRequest) {
        return vnPayService.createVnPayPaymentUrl(request, httpRequest);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public VnPayIpnResponse processVnPayIpn(Map<String, String> vnpParams) {
        return vnPayService.processVnPayIpn(vnpParams);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public VnPayCallbackResponse processVnPayReturn(Map<String, String> vnpParams) {
        return vnPayService.processVnPayReturn(vnpParams);
    }

    // xuất Báo cáo ca
    @Override
    @Transactional(readOnly = true)
    public ShiftReportResponse getShiftReport(Instant fromTime, Instant toTime, String staffUsername) {
        if (fromTime == null) {
            fromTime = Instant.now().minus(8, ChronoUnit.HOURS); // Mặc định ca 8 tiếng gần nhất
        }
        if (toTime == null) {
            toTime = Instant.now();
        }
        List<Payment> payments = paymentRepository.findShiftPayments(fromTime, toTime, staffUsername);
        BigDecimal totalCash = BigDecimal.ZERO;
        BigDecimal totalBankTransfer = BigDecimal.ZERO;
        BigDecimal totalVnPay = BigDecimal.ZERO;
        BigDecimal totalWallet = BigDecimal.ZERO;
        BigDecimal totalRefundCash = BigDecimal.ZERO;
        BigDecimal totalRefund = BigDecimal.ZERO;
        for (Payment p : payments) {
            if (p.getPaymentType() == PaymentType.REFUND) {
                totalRefund = totalRefund.add(p.getAmount());
                if (p.getPaymentMethod() == PaymentMethod.CASH) {
                    totalRefundCash = totalRefundCash.add(p.getAmount());
                }
            } else {
                if (p.getPaymentMethod() == PaymentMethod.CASH) {
                    totalCash = totalCash.add(p.getAmount());
                } else if (p.getPaymentMethod() == PaymentMethod.BANK_TRANSFER) {
                    totalBankTransfer = totalBankTransfer.add(p.getAmount());
                } else if (p.getPaymentMethod() == PaymentMethod.VN_PAY) {
                    totalVnPay = totalVnPay.add(p.getAmount());
                } else if (p.getPaymentMethod() == PaymentMethod.WALLET) {
                    totalWallet = totalWallet.add(p.getAmount());
                }
            }
        }
        BigDecimal netCashInHand = totalCash.subtract(totalRefundCash);
        List<PaymentResponse> paymentResponses = payments.stream()
                .map(billingMapper::toPaymentResponse)
                .toList();
        return ShiftReportResponse.builder()
                .staffUsername(staffUsername != null ? staffUsername : "ALL")
                .fromTime(fromTime)
                .toTime(toTime)
                .totalCashCollected(totalCash)
                .totalBankTransferCollected(totalBankTransfer)
                .totalVnPayCollected(totalVnPay)
                .totalWalletCollected(totalWallet)
                .totalRefunded(totalRefund)
                .netCashInHand(netCashInHand)
                .transactionCount(payments.size())
                .transactions(paymentResponses)
                .build();
    }

    /**
     * Đồng bộ đảm bảo Tiền phòng gốc và Tiền cọc luôn hiện diện trong sổ phụ hóa đơn (Billing Ledger).
     */
    private void ensureRoomCharge(Booking booking) {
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
    }

    private static void rejectTransferOutsideCheckout(PaymentMethod method) {
        if (method == PaymentMethod.BANK_TRANSFER) {
            throw new BusinessException(com.hotelhub.common.exception.CommonErrorCode.INVALID_REQUEST,
                    "Chuyển khoản tại quầy chỉ áp dụng khi trả phòng.");
        }
    }
}
