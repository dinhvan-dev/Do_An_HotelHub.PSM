package com.hotelhub.billing.service;

import com.hotelhub.billing.config.VnPayConfig;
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
import com.hotelhub.billing.util.VnPayUtil;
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
import com.hotelhub.property.domain.RoomStatus;
import com.hotelhub.property.domain.RoomType;
import com.hotelhub.property.repository.RoomRepository;
import com.hotelhub.property.repository.RoomTypeRepository;
import com.hotelhub.security.domain.CustomUserDetails;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.RedissonMultiLock;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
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
    private final VnPayConfig vnPayConfig;
    private final TransactionTemplate transactionTemplate;

    @Override
    @Transactional
    public void initializeBookingBilling(Booking booking) {
        log.info("[BillingService] Khởi tạo hóa đơn và tiền cọc cho đơn: {}", booking.getBookingCode());
        ensureRoomCharge(booking);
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
        ensureRoomCharge(booking);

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

        String paymentCode = BillingConstants.PREFIX_PAYMENT + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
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
                .totalPaid(netPaid)
                .totalRefunds(totalRefunds)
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

        ensureRoomCharge(booking);

        BigDecimal totalCharges = bookingChargeRepository.sumAmountByBookingId(bookingId);
        BigDecimal netPaid = paymentRepository.sumNetPaidAmountByBookingId(bookingId);

        // Hóa đơn được coi là đã tất toán khi tổng tiền phát sinh > 0 và số tiền đã thanh toán >= tổng tiền
        return totalCharges.compareTo(BigDecimal.ZERO) > 0 && netPaid.compareTo(totalCharges) >= 0;
    }

    @Override
    public PaymentResponse payDeposit(DepositPaymentRequest request) {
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

                Payment payment = new Payment();
                payment.setBookingId(booking.getId());
                payment.setPaymentCode(BillingConstants.PREFIX_DEPOSIT + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
                payment.setAmount(request.getAmount());
                payment.setPaymentMethod(request.getPaymentMethod());
                payment.setPaymentType(PaymentType.DEPOSIT);
                payment.setPaymentStatus(PaymentStatus.COMPLETED);
                payment.setNote(request.getNote() != null ? request.getNote() : "Thanh toán cọc giữ chỗ trực tuyến");
                Payment savedPayment = paymentRepository.save(payment);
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

//    @Transactional
//    public PaymentResponse executePayDepositInsideTransaction(Booking booking, DepositPaymentRequest request)
//    {
//        List<BookingStatus> confirmedStatus = List.of(BookingStatus.CONFIRMED, BookingStatus.CHECKED_IN);
//
//        for (BookingItem item : booking.getItems())
//        {
//            long totalPhysical = roomRepository
//                    .countByRoomTypeIdAndActiveTrueAndDeletedFalse(item.getRoomTypeId());
//            long bookedCount = bookingItemRepository
//                    .countBookedRoomsByRoomTypeAndDateRange(item.getRoomTypeId(), confirmedStatus, booking.getCheckInDate(), booking.getCheckOutDate());
//
//            if (totalPhysical - bookedCount <= 0)
//            {
//                log.warn("[BillingService] Hết phòng cho đơn {}. Phòng đã bị khách khác cọc trước!", booking.getBookingCode());
//
//                booking.setStatus(BookingStatus.CANCELLED);
//                booking.setCancelReason("Phòng đã hết do khách khác hoàn tất thanh toán trước");
//                bookingRepository.save(booking);
//                throw new BusinessException(BookingErrorCode.ROOM_NOT_AVAILABLE,
//                        "Rất tiếc! Phòng vừa được thanh toán bởi khách hàng khác. Vui lòng chọn ngày hoặc hạng phòng khác!");
//            }
//        }
//
//        String paymentCode = "DEP-" + UUID.randomUUID().toString().substring(0,8).toUpperCase();
//
//        Payment payment = new Payment();
//        payment.setBookingId(booking.getId());
//        payment.setPaymentCode(paymentCode);
//        payment.setAmount(request.getAmount());
//        payment.setPaymentMethod(request.getPaymentMethod());
//        payment.setPaymentType(PaymentType.DEPOSIT);
//        payment.setPaymentStatus(PaymentStatus.COMPLETED);
//        payment.setNote(request.getNote() != null ? request.getNote() : "Thanh toán cọc giữ chỗ trực tuyến");
//
//        Payment savedPayment = paymentRepository.save(payment);
//
//        booking.setStatus(BookingStatus.CONFIRMED);
//        bookingRepository.save(booking);
//
//        log.info(" [BillingService] Đã cọc thành công cho đơn {}! Trạng thái -> CONFIRMED", booking.getBookingCode());
//        return billingMapper.toPaymentResponse(savedPayment);
//    }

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
        PaymentSummaryProjection summary = paymentRepository.getPaymentSummaryByBookingId(booking.getId());
        BigDecimal grossPaid = summary.getGrossPaid();         // Tổng tiền khách nạp vào (loại trừ hoàn)
        BigDecimal totalRefunded = summary.getTotalRefunded();             // Thực thu ròng = Gross - Refunded
        if (grossPaid.compareTo(BigDecimal.ZERO) <= 0)
        {
            throw new BusinessException(BillingErrorCode.PAYMENT_AMOUNT_INVALID,
                    "Không thể hoàn tiền cho đơn chưa có giao dịch thanh toán nào");
        }

        // Tiền tối đa còn có thể hoàn = Tổng khách nạp - Tổng khách sạn đã hoàn
        BigDecimal maxRefundable = grossPaid.subtract(totalRefunded);
        if (maxRefundable.compareTo(BigDecimal.ZERO) <= 0)
        {
            throw new BusinessException(BillingErrorCode.PAYMENT_AMOUNT_INVALID,
                    "Không thể hoàn tiền cho đơn đã được hoàn cọc đầy đủ trước đó");
        }

        if (request.getRefundAmount().compareTo(maxRefundable) > 0)
        {
            throw new BusinessException(BillingErrorCode.PAYMENT_AMOUNT_INVALID,
                    "Số tiền yêu cầu hoàn (" + request.getRefundAmount() +
                            " VNĐ) vượt quá số tiền tối đa có thể hoàn (" + maxRefundable + " VNĐ)");
        }

        // BƯỚC 5: Tạo giao dịch hoàn tiền REFUND
        Payment refundPayment = new Payment();
        refundPayment.setBookingId(booking.getId());
        refundPayment.setPaymentCode(BillingConstants.PREFIX_REFUND + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        refundPayment.setAmount(request.getRefundAmount());
        refundPayment.setPaymentMethod(request.getPaymentMethod());
        refundPayment.setPaymentType(PaymentType.REFUND);
        // NẾU LÀ TIỀN MẶT -> ĐÃ CHI (COMPLETED), NẾU LÀ VNPAY -> CHỜ CHUYỂN HOÀN (PENDING)
        PaymentStatus refundStatus = (request.getPaymentMethod() == PaymentMethod.CASH)
                ? PaymentStatus.COMPLETED
                : PaymentStatus.PENDING;
        refundPayment.setPaymentStatus(refundStatus);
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

    @Override
    @Transactional
    public VnPayPaymentUrlResponse createVnPayPaymentUrl(VnPayPaymentUrlRequest request, HttpServletRequest httpRequest) {
        log.info("[VnPay] Khởi tạo URL thanh toán cho đơn: {}, Hình thức: {}",
                request.getBookingCode(), request.getPaymentType());

        // BƯỚC 1: Tìm kiếm đơn đặt phòng
        Booking booking = bookingRepository.findByBookingCodeAndDeletedFalse(request.getBookingCode())
                .orElseThrow(() -> new BusinessException(BillingErrorCode.BOOKING_NOT_FOUND,
                        "Không tìm thấy đơn đặt phòng: " + request.getBookingCode()));

        // BƯỚC 1.5: Kiểm tra quyền sở hữu khi người gọi là tài khoản GUEST (không có quyền nhân viên)
        enforceBookingPaymentAccess(booking);

        // BƯỚC 2: Kiểm tra tính hợp lệ của trạng thái đơn theo từng loại thanh toán
        if (booking.getStatus() == BookingStatus.CANCELLED) {
            log.warn("[VnPay] Đơn {} đã bị hủy, không thể tiếp tục thanh toán!", booking.getBookingCode());
            throw new BusinessException(BillingErrorCode.CANNOT_ADD_CHARGE_TO_COMPLETED_BOOKING,
                    "Đơn đặt phòng này đã bị hủy do quá hạn giữ chỗ hoặc yêu cầu của khách!");
        }
        PaymentType paymentType = request.getPaymentType();
        // 2.1. Nếu là Cọc (DEPOSIT) hoặc Trả trước 100% (FULL_PAYMENT) -> Đơn bắt buộc phải là PENDING
        if (paymentType == PaymentType.DEPOSIT || paymentType == PaymentType.FULL_PAYMENT) {
            if (booking.getStatus() != BookingStatus.PENDING) {
                log.warn("[VnPay] Đơn {} ở trạng thái {} không thể thanh toán cọc!", booking.getBookingCode(), booking.getStatus());
                throw new BusinessException(BillingErrorCode.BILL_ALREADY_SETTLED,
                        "Đơn đặt phòng này đã được xác nhận hoặc thanh toán trước đó!");
            }
        }
        // 2.2. Nếu là Tất toán số dư còn lại (SETTLEMENT) -> Đơn phải là CONFIRMED hoặc CHECKED_IN
        else if (paymentType == PaymentType.SETTLEMENT) {
            if (booking.getStatus() != BookingStatus.CONFIRMED && booking.getStatus() != BookingStatus.CHECKED_IN) {
                log.warn("[VnPay] Đơn {} ở trạng thái {} không thể tất toán!", booking.getBookingCode(), booking.getStatus());
                throw new BusinessException(BillingErrorCode.INVALID_CHARGE_AMOUNT,
                        "Chỉ có thể thanh toán số dư cho đơn đã xác nhận hoặc đang lưu trú!");
            }
        } else {
            throw new BusinessException(BillingErrorCode.INVALID_PAYMENT_METHOD,
                    "Loại thanh toán không được hỗ trợ qua VNPAY!");
        }

        // BƯỚC 3: Xác định số tiền giao dịch chính xác (Financial Calculation)
        BigDecimal paymentAmount;
        if (paymentType == PaymentType.FULL_PAYMENT) {
            paymentAmount = booking.getTotalAmount();
        } else if (paymentType == PaymentType.DEPOSIT) {
            paymentAmount = booking.getDepositAmount();
            if (paymentAmount == null || paymentAmount.compareTo(BigDecimal.ZERO) == 0) {
                paymentAmount = booking.getTotalAmount()
                        .multiply(BillingConstants.DEFAULT_DEPOSIT_RATE)
                        .setScale(0, RoundingMode.HALF_UP);
            }
            booking.setDepositAmount(paymentAmount);
            bookingRepository.save(booking);
        } else { // paymentType == PaymentType.SETTLEMENT (Thanh toán số dư còn lại)
            ensureRoomCharge(booking);
            BigDecimal totalCharges = bookingChargeRepository.sumAmountByBookingId(booking.getId());
            BigDecimal netPaid = paymentRepository.sumNetPaidAmountByBookingId(booking.getBookingId());
            BigDecimal balance = totalCharges.subtract(netPaid);
            if (balance.compareTo(BigDecimal.ZERO) <= 0) {
                log.warn("[VnPay] Đơn {} đã tất toán xong, không còn dư nợ!", booking.getBookingCode());
                throw new BusinessException(BillingErrorCode.BILL_ALREADY_SETTLED, "Hóa đơn đã được thanh toán hết, không còn số dư cần thanh toán!");
            }
            paymentAmount = balance; // Số tiền thanh toán đúng bằng số dư nợ
        }

        // Kiểm tra an toàn: Số tiền thanh toán phải đạt tối thiểu quy định
        if (paymentAmount == null || paymentAmount.compareTo(BillingConstants.MIN_VNPAY_AMOUNT) < 0) {
            log.error("[VnPay] Số tiền thanh toán không hợp lệ: {} VND", paymentAmount);
            throw new BusinessException(BillingErrorCode.PAYMENT_AMOUNT_INVALID,
                    "Số tiền thanh toán tối thiểu là 5,000 VNĐ!");
        }

        // BƯỚC 4: Tạo mã giao dịch duy nhất cho phiên thanh toán này (Anti-Collision TxnRef)
        // Format: [BOOKING_CODE]_[TIMESTAMP] (Ví dụ: BK20261026001_1729938120000)
        String vnpTxnRef = booking.getBookingCode() + "_" + System.currentTimeMillis();

        Payment pendingPayment = new Payment();
        pendingPayment.setBookingId(booking.getId());
        pendingPayment.setPaymentCode(vnpTxnRef); // Dùng vnpTxnRef làm mã tra cứu duy nhất
        pendingPayment.setAmount(paymentAmount);
        pendingPayment.setPaymentMethod(PaymentMethod.VN_PAY);
        pendingPayment.setPaymentType(request.getPaymentType());
        pendingPayment.setPaymentStatus(PaymentStatus.PENDING);
        pendingPayment.setNote("Khởi tạo phiên thanh toán VNPAY (Hết hạn sau " + BillingConstants.PAYMENT_TIMEOUT_MINUTES + " phút)");
        paymentRepository.save(pendingPayment);
        log.info("[VnPay] Đã lưu phiên thanh toán chờ PENDING: {} cho đơn: {}", vnpTxnRef, booking.getBookingCode());

        // Quy đổi sang đơn vị VNPAY yêu cầu: Số tiền x 100
        long vnpAmount = paymentAmount.multiply(BigDecimal.valueOf(100)).longValue();


        // Lấy địa chỉ IP của Client (Đã chuẩn hóa IPv4)
        String clientIp = VnPayUtil.getIpAddress(httpRequest);

        // BƯỚC 5: Thiết lập tập tham số gửi sang cổng VNPAY (VNPAY Params Assembly)
        Map<String, String> vnpParams = new HashMap<>();
        vnpParams.put("vnp_Version", vnPayConfig.getVersion());       // "2.1.0"
        vnpParams.put("vnp_Command", vnPayConfig.getCommand());       // "pay"
        vnpParams.put("vnp_TmnCode", vnPayConfig.getTmnCode());       // Mã website tại VNPAY
        vnpParams.put("vnp_Amount", String.valueOf(vnpAmount));       // Số tiền x 100
        vnpParams.put("vnp_CurrCode", "VND");                         // Đơn vị tiền tệ
        vnpParams.put("vnp_TxnRef", vnpTxnRef);                       // Mã giao dịch duy nhất

        // Nội dung thanh toán (Viết không dấu để tránh lỗi font cổng ngân hàng nội địa)
        String orderInfoDesc = switch (paymentType) {
            case FULL_PAYMENT -> "Thanh toan 100% don ";
            case DEPOSIT -> "Thanh toan coc don ";
            case SETTLEMENT -> "Thanh toan tat toan don ";
            default -> "Thanh toan don ";
        } + booking.getBookingCode();
        vnpParams.put("vnp_OrderInfo", orderInfoDesc);

        vnpParams.put("vnp_OrderType", vnPayConfig.getOrderType());   // "other" (Du lịch / Khách sạn)
        vnpParams.put("vnp_Locale", "vn");                            // Ngôn ngữ giao diện tiếng Việt
        vnpParams.put("vnp_ReturnUrl", vnPayConfig.getReturnUrl());   // URL redirect khi khách thanh toán xong
        vnpParams.put("vnp_IpAddr", clientIp);                        // IP Client thực hiện thanh toán
        vnpParams.put("vnp_CreateDate", VnPayConfig.getCurrentDateStr()); // yyyyMMddHHmmss (GMT+7)
        vnpParams.put("vnp_ExpireDate", VnPayConfig.getExpireDateStr(BillingConstants.PAYMENT_TIMEOUT_MINUTES)); // Hết hạn sau 15 phút

        // Nếu khách hàng chỉ định trước ngân hàng (VNBANK, VNPAYQR, INTCARD...)
        if (request.getBankCode() != null && !request.getBankCode().isBlank()) {
            vnpParams.put("vnp_BankCode", request.getBankCode().trim());
        }

        // BƯỚC 6: Sắp xếp tham số, tính chữ ký HMAC-SHA512 và tạo Payment URL hoàn chỉnh
        String paymentUrl = VnPayUtil.buildPaymentUrl(
                vnPayConfig.getPaymentUrl(),
                vnpParams,
                vnPayConfig.getHashSecret()
        );

        log.info(" [VnPay] Tạo URL thanh toán thành công cho đơn: {}. Số tiền: {} VND. TxnRef: {}",
                booking.getBookingCode(), paymentAmount, vnpTxnRef);

        // BƯỚC 7: Đóng gói Response trả về cho Frontend
        return VnPayPaymentUrlResponse.builder()
                .paymentUrl(paymentUrl)
                .bookingCode(booking.getBookingCode())
                .amount(paymentAmount)
                .paymentType(request.getPaymentType())
                .build();
    }

    private void enforceBookingPaymentAccess(Booking booking) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return;
        }
        boolean isStaff = authentication.getAuthorities().stream()
                .anyMatch(a -> {
                    String role = a.getAuthority();
                    return "ROLE_ADMIN".equals(role)
                            || "ROLE_MANAGER".equals(role)
                            || "ROLE_RECEPTIONIST".equals(role)
                            || "ROLE_ACCOUNTANT".equals(role);
                });
        if (isStaff) {
            return;
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof CustomUserDetails userDetails) {
            Guest ownerGuest = guestRepository.findByUserIdAndDeletedFalse(userDetails.getId()).orElse(null);
            if (ownerGuest == null || !ownerGuest.getId().equals(booking.getGuestId())) {
                log.warn("[VnPay] Tài khoản {} cố gắng tạo link thanh toán cho đơn không thuộc sở hữu: {}",
                        userDetails.getUsername(), booking.getBookingCode());
                throw new AccessDeniedException("Bạn không có quyền thanh toán cho đơn đặt phòng này");
            }
        } else {
            throw new AccessDeniedException("Bạn không có quyền thanh toán cho đơn đặt phòng này");
        }
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public VnPayIpnResponse processVnPayIpn(Map<String, String> vnpParams) {
        log.info("[VnPay IPN] Nhận Webhook thông báo từ VNPAY: {}", vnpParams);
        VnPayExecutionResult result = processVnPayPaymentCore(vnpParams);
        return switch (result.getResponseCode()) {
            case BillingConstants.VNP_CODE_SUCCESS -> VnPayIpnResponse.success();
            case BillingConstants.VNP_CODE_ORDER_NOT_FOUND -> VnPayIpnResponse.orderNotFound();
            case BillingConstants.VNP_CODE_ALREADY_CONFIRMED -> VnPayIpnResponse.orderAlreadyConfirmed();
            case BillingConstants.VNP_CODE_INVALID_AMOUNT -> VnPayIpnResponse.invalidAmount();
            case BillingConstants.VNP_CODE_INVALID_SIGNATURE -> VnPayIpnResponse.invalidSignature();
            default -> VnPayIpnResponse.unknownError(result.getMessage());
        };
    }


    private enum VnPayConfirmOutcome
    {
        CONFIRMED,
        ALREADY_CONFIRMED,
        CANCELLED_OUT_OF_ROOM,
        CANCELLED_BY_EXPIRATION,
        LOCK_FAILED
    }

    // Bọc logic chốt phòng bằng Redisson MultiLock + TransactionTemplate độc lập bên trong Lock
    private VnPayConfirmOutcome executeSuccessfulPaymentInsideLock(Booking booking, BigDecimal paidAmount,
                                                                   PaymentType paymentType, String vnpTxnRef,
                                                                   String vnpTransactionNo, String bankCode)
    {
        // sắp xếp mã hạng phòng tăng dần để khi khóa nhiều loại phòng không bị khóa chéo
        List<String> sortedRoomTypeIds = booking.getItems().stream()
                .map(BookingItem::getRoomTypeId)
                .distinct()
                .sorted()
                .toList();

        List<RLock> lockList = sortedRoomTypeIds.stream()
                .map(id -> redissonClient.getLock("lock:roomtype:" + id))
                .toList();

        // Khóa gộp nhều hạng phòng cùng lúc bằng Rediss
        RedissonMultiLock multiLock = new RedissonMultiLock(lockList.toArray(new RLock[0]));
        String paymentCode = BillingConstants.PREFIX_VNPAY + vnpTransactionNo;

        try
        {
            // thử xin khóa : chờ tối đa 5s, giữ khóa tối đa 10s
            boolean acquired = multiLock.tryLock(5, 10, TimeUnit.SECONDS);
            if (!acquired)
            {
                log.warn("[VnPay IPN] Không thể lấy khóa phân tán cho đơn: {}", booking.getBookingCode());
                return VnPayConfirmOutcome.LOCK_FAILED; // không lấy được khóa
            }

            // mở giao dịch DB bên trong khóa -> lưu DB xong hẵn mới thoát ra nhả khóa
            return transactionTemplate.execute(status -> {
                // Bước 1 : Kiểm tra lại lần 2 xem mã giao dịch VNPAY này đã ược lưu trước đó chưa
                if (paymentRepository.existsByPaymentCodeAndDeletedFalse(paymentCode))
                {
                    log.info("[VnPay IPN] Giao dịch {} đã được luồng khác xác nhận rồi. Bỏ qua!", paymentCode);
                    return VnPayConfirmOutcome.ALREADY_CONFIRMED;
                }

                // Bước 2 Đọc lại thông tin đơn hàng mới nhất từ DB sau khi đã giữ được khóa
                Booking freshBooking = bookingRepository.findByIdWithItems(booking.getId())
                        .orElseThrow(() -> new BusinessException(BillingErrorCode.BOOKING_NOT_FOUND));

                // nếu hàm khác xac nhận chờ đơn rồi thì dừng luôn
                if (freshBooking.getStatus() == BookingStatus.CONFIRMED)
                {
                    return VnPayConfirmOutcome.ALREADY_CONFIRMED;
                }

                // Nếu đơn hàng bị hủy do hết giờ giữ chổ ngay trước khi khách thanh toán -> ghi nhận tiền và tạo lệnh hoàn tiền
                if (freshBooking.getStatus() == BookingStatus.CANCELLED)
                {
                    recordSuccessfulPayment(freshBooking, paidAmount, paymentType, vnpTxnRef, vnpTransactionNo, bankCode);
                    triggerAutoRefund(freshBooking, paidAmount, vnpTransactionNo, "Đơn hàng đã bị hủy do quá hạn thanh toán");
                    return VnPayConfirmOutcome.CANCELLED_BY_EXPIRATION;
                }

                // Bước 3 : Kiểm tra lại số phòng trống thực tế lần cuối cho từng hạng phòng đơn
                List<BookingStatus> activeStatuses = List.of(BookingStatus.CONFIRMED, BookingStatus.CHECKED_IN);
                Map<String, Long> requiredRoomPerType = freshBooking.getItems().stream().collect(Collectors.groupingBy(BookingItem::getRoomTypeId, Collectors.counting()));
                for (Map.Entry<String, Long> entry : requiredRoomPerType.entrySet()) {
                    String roomTypeId = entry.getKey(); //
                    long requiredCount = entry.getValue(); // số phòng đơn này cần

                    long totalPhysical = roomRepository.countByRoomTypeIdAndStatusNotAndActiveTrueAndDeletedFalse(
                            roomTypeId, RoomStatus.MAINTENANCE); // tổng số phòng có sẵn (loại trừ phòng bảo trì)
                    long bookedCount = bookingItemRepository.countBookedRoomsByRoomTypeAndDateRange(roomTypeId, activeStatuses, freshBooking.getCheckInDate(), freshBooking.getCheckOutDate()); // số phòng đã có khách chốt

                    // số phòng còn trống = Tổng số phòng vật lý - số phòng đã có khách đặt
                    long available = totalPhysical - bookedCount;

                    // nếu không đủ phòng -> hủy đơn và tạo hoàn tiền tự động
                    if (available < requiredCount) {
                        log.error("CRITICAL: Đơn {} đã trả tiền nhưng hạng phòng {} hết phòng (còn {}, cần {})!",
                                freshBooking.getBookingCode(), roomTypeId, available, requiredCount);
                        recordSuccessfulPayment(freshBooking, paidAmount, paymentType, vnpTxnRef, vnpTransactionNo, bankCode);
                        triggerAutoRefund(freshBooking, paidAmount, vnpTransactionNo, "hết phòng trống thực tế ");
                        freshBooking.setStatus(BookingStatus.CANCELLED);
                        freshBooking.setCancelledAt(Instant.now());
                        freshBooking.setCancelReason("Hết phòng - Hệ thống đã tự động hoàn tền giao dịch" + vnpTransactionNo);
                        bookingRepository.save(freshBooking);
                        return VnPayConfirmOutcome.CANCELLED_OUT_OF_ROOM;
                    }
                }

                // BƯớc 4 : Đủ phòng Lưu giao dịch thanh toán thành công và chuyển đơn sang đã xác nhật (không hoàn tiền)
                recordSuccessfulPayment(freshBooking, paidAmount, paymentType, vnpTxnRef, vnpTransactionNo, bankCode);
                freshBooking.setStatus(BookingStatus.CONFIRMED);
                bookingRepository.save(freshBooking);
                log.info("[VnPay IPN] Xác nhận đơn hàng thành công: {} -> CONFIRMED", freshBooking.getBookingCode());
                return VnPayConfirmOutcome.CONFIRMED;
            });
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            log.error("[VnPay IPN] Luồng bị ngắt trong lúc chờ lấy khóa phòng: {}", e.getMessage());
            return VnPayConfirmOutcome.LOCK_FAILED;
        }
        finally
        {
            // nhả khóa an toàn sau khi giao dịch DB đã lưu hoàn tất
            if (multiLock.isHeldByCurrentThread())
            {
                multiLock.unlock();
            }
        }
    }


    @Override
    // Tắt giao dịch DB ở tầng ngoài để lấy khóa Redis trước, giống processVnPayIpn
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public VnPayCallbackResponse processVnPayReturn(Map<String, String> vnpParams) {
        log.info("[VnPay Return] Khách hàng quay về từ trình duyệt VNPAY: {}", vnpParams);
        VnPayExecutionResult result = processVnPayPaymentCore(vnpParams);

        return VnPayCallbackResponse.builder()
                .success(result.isSuccess())
                .bookingCode(result.getBookingCode())
                .transactionNo(result.getTransactionNo())
                .amount(result.getAmount())
                .bankCode(result.getBankCode())
                .message(result.getMessage())
                .build();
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
        BigDecimal totalVnPay = BigDecimal.ZERO;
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
                } else if (p.getPaymentMethod() == PaymentMethod.VN_PAY) {
                    totalVnPay = totalVnPay.add(p.getAmount());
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
                .totalVnPayCollected(totalVnPay)
                .totalRefunded(totalRefund)
                .netCashInHand(netCashInHand)
                .transactionCount(payments.size())
                .transactions(paymentResponses)
                .build();
    }

    private String getFriendlyVnPayErrorMessage(String responseCode)
    {
        if (responseCode == null)
        {
            return "Giao dịch không thành công.";
        }
        return switch (responseCode)
        {
            case "24" -> "Giao dịch không thành công do quý khách đã hủy thanh toán.";
            case "51" -> "Tài khoản của quý khách không đủ số dư để thực hiện giao dịch.";
            case "65" -> "Tài khoản của quý khách đã vượt quá hạn mức giao dịch trong ngày.";
            case "75" -> "Ngân hàng thanh toán đang bảo trì. Quý khách vui lòng thử lại sau.";
            case "79" -> "Giao dịch không thành công do quý khách nhập sai mật khẩu/mã OTP quá số lần quy định.";
            case "11" -> "Giao dịch đã hết hạn chờ thanh toán. Quý khách vui lòng thực hiện lại đơn mới.";
            default -> "Thanh toán không thành công (Mã lỗi VNPAY: " + responseCode + "). Quý khách vui lòng thử lại hoặc liên hệ lễ tân!";
        };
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

    private VnPayExecutionResult processVnPayPaymentCore(Map<String, String> vnpParams)
    {
        // 1. Xác thực chữ ký số (Checksum)
        String vnpSecureHash = vnpParams.get("vnp_SecureHash");
        boolean isValidSignature = VnPayUtil.verifySignature(vnpParams, vnpSecureHash, vnPayConfig.getHashSecret());
        if (!isValidSignature)
        {
            log.error(" [VnPay Core] Chữ ký số không hợp lệ!");
            return new VnPayExecutionResult(false, BillingConstants.VNP_CODE_INVALID_SIGNATURE,
                    "chữ ký giao dịch không hợp lệ",
                    null, null, null, null, false);
        }

        // 2. Trích xuất thông tin giao dịch
        String vnpTxnRef = vnpParams.get("vnp_TxnRef");
        if (vnpTxnRef == null || !vnpTxnRef.contains("_"))
        {
            log.error(" [VnPay Core] Mã giao dịch vnp_TxnRef không đúng định dạng: {}", vnpTxnRef);
            return new VnPayExecutionResult(false, BillingConstants.VNP_CODE_ORDER_NOT_FOUND,
                    "Mã giao dịch không đúng định dạng",
                    null, null, null, null, false);
        }

        String bookingCode = vnpTxnRef.split("_")[0];
        String vnpResponseCode = vnpParams.get("vnp_ResponseCode");
        String vnpTransactionNo = vnpParams.get("vnp_TransactionNo");
        String bankCode = vnpParams.get("vnp_BankCode");
        long vnpAmountLong = Long.parseLong(vnpParams.getOrDefault("vnp_Amount", "0"));
        BigDecimal paidAmount = BigDecimal.valueOf(vnpAmountLong).divide(BigDecimal.valueOf(100));

        // 3. Tìm Booking trong Database
        Booking booking = bookingRepository.findByBookingCodeAndDeletedFalse(bookingCode)
                .orElse(null);
        if (booking == null)
        {
            log.warn(" [VnPay Core] Không tìm thấy đơn hàng: {}", bookingCode);
            return new VnPayExecutionResult(false, BillingConstants.VNP_CODE_ORDER_NOT_FOUND,
                    "Không tìm thấy đơn đặt phòng tương ứng",
                    bookingCode, null, null, null, false);
        }

        // 4. Chống xử lý trùng lặp (Idempotency Guard)
        String paymentCode = BillingConstants.PREFIX_VNPAY + vnpTransactionNo;
        if (paymentRepository.existsByPaymentCodeAndDeletedFalse(paymentCode))
        {
            log.info(" [VnPay Core] Giao dịch {} đã được ghi nhận trước đó.", paymentCode);
            return new VnPayExecutionResult(true, BillingConstants.VNP_CODE_ALREADY_CONFIRMED,
                    "Giao dịch đã được xác nhận trước đó",
                    bookingCode, vnpTransactionNo, paidAmount, bankCode, false);
        }

        // 4.1. Lấy thông tin phiên thanh toán chờ PENDING đã lưu lúc tạo URL
        Payment pendingPayment = paymentRepository.findByPaymentCodeAndDeletedFalse(vnpTxnRef).orElse(null);
        PaymentType currentPaymentType = (pendingPayment != null) ? pendingPayment.getPaymentType() : PaymentType.DEPOSIT;
        // 4.2. XỬ LÝ THANH TOÁN TẤT TOÁN SỐ DƯ (SETTLEMENT)
        if (currentPaymentType == PaymentType.SETTLEMENT) {
            if (!BillingConstants.VNP_CODE_SUCCESS.equals(vnpResponseCode)) {
                transactionTemplate.executeWithoutResult(s -> recordFailedPayment(booking, paidAmount, PaymentType.SETTLEMENT, vnpTxnRef, vnpResponseCode));
                return new VnPayExecutionResult(false, vnpResponseCode,
                        getFriendlyVnPayErrorMessage(vnpResponseCode),
                        bookingCode, vnpTransactionNo, paidAmount, bankCode, false);
            }
            // Thanh toán số dư thành công: Lưu Payment COMPLETED, không cần chạy lại Redisson Lock phòng
            transactionTemplate.executeWithoutResult(s -> recordFailedPayment(booking, paidAmount, PaymentType.SETTLEMENT, vnpTxnRef, vnpResponseCode));
            log.info("🎉 [VnPay IPN] Đã tất toán số dư nợ thành công cho đơn: {}. Số tiền: {} VNĐ", bookingCode, paidAmount);
            return new VnPayExecutionResult(true, BillingConstants.VNP_CODE_SUCCESS,
                    "Thanh toán số dư thành công! Hóa đơn đã được tất toán.",
                    bookingCode, vnpTransactionNo, paidAmount, bankCode, false);
        }
        // 4.3. NẾU LÀ CỌC (DEPOSIT / FULL_PAYMENT): Kiểm tra đơn hàng đã CONFIRMED từ trước
        if (booking.getStatus() == BookingStatus.CONFIRMED) {
            log.info(" [VnPay Core] Đơn hàng {} đã ở trạng thái CONFIRMED trước đó.", bookingCode);
            return new VnPayExecutionResult(true, BillingConstants.VNP_CODE_ALREADY_CONFIRMED,
                    "Đơn đặt phòng đã được xác nhận trước đó",
                    bookingCode, vnpTransactionNo, paidAmount, bankCode, false);
        }
        // 4.4. Kiểm tra đơn hàng đã bị HỦY (Do quá hạn 15 phút hoặc lễ tân/khách hủy trước đó)
        if (booking.getStatus() == BookingStatus.CANCELLED) {
            log.warn("⚠️ [VnPay Core] Đơn hàng {} đã bị HỦY nhưng nhận được thanh toán từ VNPAY! ResponseCode: {}",
                    bookingCode, vnpResponseCode);
            if (BillingConstants.VNP_CODE_SUCCESS.equals(vnpResponseCode)) {
                PaymentType type = (booking.getTotalAmount() != null && paidAmount.compareTo(booking.getTotalAmount()) == 0)
                        ? PaymentType.FULL_PAYMENT : PaymentType.DEPOSIT;
                transactionTemplate.executeWithoutResult(s -> {
                    recordSuccessfulPayment(booking, paidAmount, type, vnpTxnRef, vnpTransactionNo, bankCode);
                    triggerAutoRefund(booking, paidAmount, vnpTransactionNo, "Đơn hàng đã hủy do quá hạn thanh toán");
                });
                return new VnPayExecutionResult(false, BillingConstants.VNP_CODE_UNKNOWN_ERROR,
                        "Đơn đặt phòng đã bị hủy do quá thời gian thanh toán. Hệ thống sẽ hoàn lại số tiền giao dịch " + vnpTransactionNo,
                        bookingCode, vnpTransactionNo, paidAmount, bankCode, true);
            }
            return new VnPayExecutionResult(false, vnpResponseCode,
                    "Đơn đặt phòng đã bị hủy: " + getFriendlyVnPayErrorMessage(vnpResponseCode),
                    bookingCode, vnpTransactionNo, paidAmount, bankCode, false);
        }
        // 4.5. Chặn các trạng thái không hợp lệ khác (CHECKED_OUT, NO_SHOW...)
        if (booking.getStatus() != BookingStatus.PENDING) {
            log.error(" [VnPay Core] Đơn hàng {} ở trạng thái không thể nhận thanh toán cọc: {}",
                    bookingCode, booking.getStatus());
            return new VnPayExecutionResult(false, BillingConstants.VNP_CODE_UNKNOWN_ERROR,
                    "Trạng thái đơn hàng không hợp lệ để nhận thanh toán cọc: " + booking.getStatus(),
                    bookingCode, vnpTransactionNo, paidAmount, bankCode, false);
        }

        // 5. Đối soát số tiền (Amount Reconciliation)
        BigDecimal expectedDeposit = booking.getDepositAmount();
        if (expectedDeposit == null || expectedDeposit.compareTo(BigDecimal.ZERO) <= 0)
        {
            if (booking.getTotalAmount() != null)
            {
                expectedDeposit = booking.getTotalAmount()
                        .multiply(BillingConstants.DEFAULT_DEPOSIT_RATE)
                        .setScale(0, RoundingMode.HALF_UP);
            }
        }
        boolean isDepositMatch = expectedDeposit != null &&
                paidAmount.compareTo(expectedDeposit) == 0;
        boolean isTotalMatch = booking.getTotalAmount() != null &&
                paidAmount.compareTo(booking.getTotalAmount()) == 0;

        if (!isDepositMatch && !isTotalMatch)
        {
            log.error(" [VnPay Core] Sai lệch số tiền! Nhận: {} VNĐ, Cọc cần thu: {} VNĐ, Tổng tiền: {} VNĐ", paidAmount, booking.getDepositAmount(), booking.getTotalAmount());
            return new VnPayExecutionResult(false, BillingConstants.VNP_CODE_INVALID_AMOUNT,
                    "Số tiền thanh toán không khớp với đơn hàng!",
                    bookingCode, vnpTransactionNo, paidAmount, bankCode, false);
        }

        // 6. Xử lý khi khách hủy hoặc quẹt thẻ lỗi trên VNPay
        if (!BillingConstants.VNP_CODE_SUCCESS.equals(vnpResponseCode))
        {
            log.warn(" [VnPay Core] Giao dịch không thành công từ phía VNPay. Mã lỗi: {}", vnpResponseCode);
            PaymentType failPaymentType = isTotalMatch ? PaymentType.FULL_PAYMENT : PaymentType.DEPOSIT;
            // mở giao dịch để lưu lịch sử thanh toán
            transactionTemplate.executeWithoutResult(s -> recordFailedPayment(booking, paidAmount, failPaymentType, vnpTxnRef, vnpResponseCode));
            return new VnPayExecutionResult(false, vnpResponseCode,
                    getFriendlyVnPayErrorMessage(vnpResponseCode),
                    bookingCode,
                    vnpTransactionNo,
                    paidAmount, bankCode,
                    false);
        }

        // 7. Thanh toán thành công -> Chốt phòng có Lock phân tán
        PaymentType paymentType = isTotalMatch ? PaymentType.FULL_PAYMENT : PaymentType.DEPOSIT;

        // hứng kết quả thực tế sau khi chạy xong trong Lock và Transaction
        VnPayConfirmOutcome outcome = executeSuccessfulPaymentInsideLock(booking, paidAmount, paymentType, vnpTxnRef, vnpTransactionNo, bankCode);
        // trả kê quả tương ứng với từng trường hợp
        return switch (outcome)
        {
            // trường hợp 1 : Đủ phòng , chốt ơn thành công
            case CONFIRMED -> new VnPayExecutionResult(
                    true, BillingConstants.VNP_CODE_SUCCESS,
                    "Thanh toán thành công, đơn đặt phòng được xác nhận", bookingCode, vnpTransactionNo, paidAmount, bankCode, false
            );

            // trường hợp 2 : Luồng khác (IPN hoặc Return) vừa chốt đơn này trước đó rồi
            case ALREADY_CONFIRMED -> new VnPayExecutionResult(
                    true, BillingConstants.VNP_CODE_ALREADY_CONFIRMED,
                    "Giao dịch đã được xác nhận trước đó.",
                    bookingCode, vnpTransactionNo, paidAmount, bankCode, false);

            // Trường hợp 3: Đã trừ tiền nhưng hết phòng -> Báo lỗi cho khách (false), nhưng vẫn trả mã "00" cho VNPAY đỡ gọi lại
            case CANCELLED_OUT_OF_ROOM -> new VnPayExecutionResult(
                    false, BillingConstants.VNP_CODE_SUCCESS,
                    "Rất tiếc! Phòng đã được thanh toán bởi khách khác trong thời gian bạn giao dịch. Hệ thống sẽ tự động hoàn tiền giao dịch " + vnpTransactionNo,
                    bookingCode, vnpTransactionNo, paidAmount, bankCode, true);

            // Trường hợp 4: Đơn vừa bị hủy quá hạn 5 phút ngay lúc khách thanh toán -> Tạo lệnh hoàn tiền
            case CANCELLED_BY_EXPIRATION -> new VnPayExecutionResult(
                    false, BillingConstants.VNP_CODE_SUCCESS,
                    "Đơn đặt phòng đã bị hủy do quá thời gian thanh toán. Hệ thống sẽ tự động hoàn tiền giao dịch " + vnpTransactionNo,
                    bookingCode, vnpTransactionNo, paidAmount, bankCode, true);

            // Trường hợp 5: Không xin được khóa Redis sau 5 giây -> Báo VNPAY thử gọi lại sau
            case LOCK_FAILED -> new VnPayExecutionResult(
                    false, BillingConstants.VNP_CODE_UNKNOWN_ERROR,
                    "Hệ thống đang xử lý đồng thời, vui lòng thử lại sau giây lát.",
                    bookingCode, vnpTransactionNo, paidAmount, bankCode, false);

        };
    }

    private void recordSuccessfulPayment(Booking booking,
                                         BigDecimal amount,
                                         PaymentType type,
                                         String vnpTxnRef,
                                         String vnpTxnNO,
                                         String bankCode) {
        Payment payment = null;
        if (vnpTxnRef != null) {
            payment = paymentRepository.findByPaymentCodeAndDeletedFalse(vnpTxnRef).orElse(null);
        }

        if (payment == null) {
            payment = new Payment();
            payment.setBookingId(booking.getId());
            payment.setPaymentMethod(PaymentMethod.VN_PAY);
            payment.setPaymentType(type);
        }

        // CẬP NHẬT MÃ THANH TOÁN CHÍNH THỨC ĐỂ CHỐNG GHI ĐÚP VÀ ĐỐI SOÁT
        if (vnpTxnNO != null && !vnpTxnNO.isBlank()) {
            payment.setPaymentCode(BillingConstants.PREFIX_VNPAY + vnpTxnNO);
        }
        payment.setAmount(amount);
        payment.setPaymentStatus(PaymentStatus.COMPLETED);
        payment.setNote(String.format("Thanh toán VNPAY thành công qua ngân hàng: %s (Mã GD VNPAY: %s, Phiên: %s)", bankCode, vnpTxnNO, vnpTxnRef));
        paymentRepository.save(payment);
    }

    private void recordFailedPayment(Booking booking, BigDecimal amount, PaymentType type, String vnpTxnRef, String responseCode)
    {
        Payment payment = null;
        if (vnpTxnRef != null)
        {
            payment = paymentRepository.findByPaymentCodeAndDeletedFalse(vnpTxnRef).orElse(null);
        }

        if (payment == null)
        {
            payment = new Payment();
            payment.setBookingId(booking.getId());
            payment.setPaymentCode(BillingConstants.PREFIX_VNPAY_FAILED + UUID.randomUUID().toString().substring(0, 8));
            payment.setPaymentMethod(PaymentMethod.VN_PAY);
            payment.setPaymentType(type);
        }
        payment.setAmount(amount);
        payment.setPaymentStatus(PaymentStatus.FAILED); // Chuyển từ PENDING -> FAILED
        payment.setNote(String.format("Khách hàng hủy hoặc thanh toán thất bại trên VNPAY (Mã lỗi: %s)", responseCode));
        paymentRepository.save(payment);
    }

    private void triggerAutoRefund(Booking booking, BigDecimal amount, String vnpTransactionNo, String reason)
    {
        String refundCode = BillingConstants.PREFIX_AUTO_REFUND + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

        Payment refundPayment = new Payment();
        refundPayment.setBookingId(booking.getId());
        refundPayment.setPaymentCode(refundCode);
        refundPayment.setAmount(amount);
        refundPayment.setPaymentMethod(PaymentMethod.VN_PAY);
        refundPayment.setPaymentType(PaymentType.REFUND);
        refundPayment.setPaymentStatus(PaymentStatus.PENDING); // Trạng thái CHỜ HOÀN TIỀN cho kế toán xử lý
        refundPayment.setNote(String.format("Lệnh hoàn tiền tự động do %s (Mã GD VNPAY: %s)", reason, vnpTransactionNo));
        paymentRepository.save(refundPayment);
        log.info(" [Auto Refund] Đã tạo lệnh hoàn tiền tự động {} cho đơn {}: {} VNĐ (Trạng thái: PENDING)",
                refundCode, booking.getBookingCode(), amount);
    }

}
