package com.hotelhub.billing.service;

import com.hotelhub.billing.config.VnPayConfig;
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
import org.springframework.transaction.annotation.Transactional;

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
    private final VnPayConfig vnPayConfig;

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

        log.info(" [BillingService] Đã cọc thành công cho đơn {}! Trạng thái -> CONFIRMED", booking.getBookingCode());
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

    @Override
    @Transactional(readOnly = true)
    public VnPayPaymentUrlResponse createVnPayPaymentUrl(VnPayPaymentUrlRequest request, HttpServletRequest httpRequest) {
        log.info("[VnPay] Khởi tạo URL thanh toán cho đơn: {}, Hình thức: {}",
                request.getBookingCode(), request.getPaymentType());

        // BƯỚC 1: Tìm kiếm đơn đặt phòng
        Booking booking = bookingRepository.findByBookingCodeAndDeletedFalse(request.getBookingCode())
                .orElseThrow(() -> new BusinessException(BillingErrorCode.BOOKING_NOT_FOUND,
                        "Không tìm thấy đơn đặt phòng: " + request.getBookingCode()));

        // BƯỚC 2: Kiểm tra tính hợp lệ của trạng thái đơn (State Machine Guard)
        if (booking.getStatus() == BookingStatus.CONFIRMED || booking.getStatus() == BookingStatus.CHECKED_IN) {
            log.warn("[VnPay] Đơn {} đã được xác nhận thanh toán trước đó!", booking.getBookingCode());
            throw new BusinessException(BillingErrorCode.BILL_ALREADY_SETTLED,
                    "Đơn đặt phòng này đã được xác nhận hoặc thanh toán trước đó!");
        }

        if (booking.getStatus() == BookingStatus.CANCELLED) {
            log.warn("[VnPay] Đơn {} đã bị hủy, không thể tiếp tục thanh toán!", booking.getBookingCode());
            throw new BusinessException(BillingErrorCode.CANNOT_ADD_CHARGE_TO_COMPLETED_BOOKING,
                    "Đơn đặt phòng này đã bị hủy do quá hạn giữ chỗ hoặc yêu cầu của khách!");
        }

        if (booking.getStatus() != BookingStatus.PENDING) {
            log.warn("[VnPay] Đơn {} ở trạng thái không hợp lệ: {}", booking.getBookingCode(), booking.getStatus());
            throw new BusinessException(BillingErrorCode.INVALID_CHARGE_AMOUNT,
                    "Đơn đặt phòng không ở trạng thái chờ thanh toán!");
        }

        // BƯỚC 3: Xác định số tiền giao dịch chính xác (Financial Calculation)
        BigDecimal paymentAmount;
        if (request.getPaymentType() == PaymentType.FULL_PAYMENT) {
            paymentAmount = booking.getTotalAmount();
        } else if (request.getPaymentType() == PaymentType.DEPOSIT) {
            paymentAmount = booking.getDepositAmount();
            // Nếu đơn cọc nhưng depositAmount chưa được gán hoặc <= 0, fallback tính theo chính sách cọc (vd: 30%)
            if (paymentAmount == null || paymentAmount.compareTo(BigDecimal.ZERO) <= 0) {
                paymentAmount = booking.getTotalAmount().multiply(BigDecimal.valueOf(0.3)); // Mặc định cọc 30%
            }
        } else {
            throw new BusinessException(BillingErrorCode.INVALID_PAYMENT_METHOD,
                    "Loại thanh toán không được hỗ trợ qua VNPAY!");
        }

        // Kiểm tra an toàn: Số tiền thanh toán phải lớn hơn 0 và tối thiểu 5,000 VND theo quy định VNPAY
        if (paymentAmount == null || paymentAmount.compareTo(BigDecimal.valueOf(5000)) < 0) {
            log.error("[VnPay] Số tiền thanh toán không hợp lệ: {} VND", paymentAmount);
            throw new BusinessException(BillingErrorCode.PAYMENT_AMOUNT_INVALID,
                    "Số tiền thanh toán tối thiểu là 5,000 VNĐ!");
        }

        // BƯỚC 4: Tạo mã giao dịch duy nhất cho phiên thanh toán này (Anti-Collision TxnRef)
        // Format: [BOOKING_CODE]_[TIMESTAMP] (Ví dụ: BK20261026001_1729938120000)
        String vnpTxnRef = booking.getBookingCode() + "_" + System.currentTimeMillis();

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
        String orderInfoDesc = (request.getPaymentType() == PaymentType.FULL_PAYMENT ? "Thanh toan 100% don " : "Thanh toan coc don ")
                + booking.getBookingCode();
        vnpParams.put("vnp_OrderInfo", orderInfoDesc);

        vnpParams.put("vnp_OrderType", vnPayConfig.getOrderType());   // "other" (Du lịch / Khách sạn)
        vnpParams.put("vnp_Locale", "vn");                            // Ngôn ngữ giao diện tiếng Việt
        vnpParams.put("vnp_ReturnUrl", vnPayConfig.getReturnUrl());   // URL redirect khi khách thanh toán xong
        vnpParams.put("vnp_IpAddr", clientIp);                        // IP Client thực hiện thanh toán
        vnpParams.put("vnp_CreateDate", VnPayConfig.getCurrentDateStr()); // yyyyMMddHHmmss (GMT+7)
        vnpParams.put("vnp_ExpireDate", VnPayConfig.getExpireDateStr(15)); // Hết hạn sau 15 phút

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

        log.info("✅ [VnPay] Tạo URL thanh toán thành công cho đơn: {}. Số tiền: {} VND. TxnRef: {}",
                booking.getBookingCode(), paymentAmount, vnpTxnRef);

        // BƯỚC 7: Đóng gói Response trả về cho Frontend
        return VnPayPaymentUrlResponse.builder()
                .paymentUrl(paymentUrl)
                .bookingCode(booking.getBookingCode())
                .amount(paymentAmount)
                .paymentType(request.getPaymentType())
                .build();
    }

    @Override
    public VnPayIpnResponse processVnPayIpn(Map<String, String> vnpParams) {
        log.info("[VnPay IPN] Nhận Webhook thông báo giao dịch từ VNPAY: {}", vnpParams);

        // BƯỚC 1: XÁC THỰC CHỮ KÝ SỐ (CHECKSUM INTEGRITY)
        String vnpSecureHash = vnpParams.get("vnp_SecureHash");
        boolean isValidSignature = VnPayUtil.verifySignature(vnpParams, vnpSecureHash, vnPayConfig.getHashSecret());

        if (!isValidSignature) {
            log.error("❌ [VnPay IPN] Chữ ký số không hợp lệ! Nghi vấn bị can thiệp request.");
            return VnPayIpnResponse.invalidSignature(); // Trả mã 97
        }

        // BƯỚC 2: TRÍCH XUẤT THÔNG TIN GIAO DỊCH
        // vnp_TxnRef có dạng: [bookingCode]_[timestamp]
        String vnpTxnRef = vnpParams.get("vnp_TxnRef");
        if (vnpTxnRef == null || !vnpTxnRef.contains("_")) {
            log.error("❌ [VnPay IPN] Mã giao dịch không đúng định dạng: {}", vnpTxnRef);
            return VnPayIpnResponse.orderNotFound(); // Trả mã 01
        }

        String bookingCode = vnpTxnRef.split("_")[0];
        String vnpResponseCode = vnpParams.get("vnp_ResponseCode"); // "00" = Thành công
        String vnpTransactionNo = vnpParams.get("vnp_TransactionNo"); // Mã GD nội bộ của VNPAY
        String bankCode = vnpParams.get("vnp_BankCode");

        // Chuyển đổi số tiền từ VNPAY (chia 100)
        long vnpAmountLong = Long.parseLong(vnpParams.getOrDefault("vnp_Amount", "0"));
        BigDecimal paidAmount = BigDecimal.valueOf(vnpAmountLong).divide(BigDecimal.valueOf(100));

        // BƯỚC 3: KIỂM TRA ĐƠN ĐẶT PHÒNG TRONG DATABASE
        Booking booking = bookingRepository.findByBookingCodeAndDeletedFalse(bookingCode).orElse(null);
        if (booking == null) {
            log.warn("❌ [VnPay IPN] Không tìm thấy đơn hàng tương ứng với mã: {}", bookingCode);
            return VnPayIpnResponse.orderNotFound(); // Trả mã 01
        }

        // BƯỚC 4: KIỂM TRA TÍNH LŨY THỪA / TRÙNG LẶP (IDEMPOTENCY GUARD)
        // Nếu đơn hàng đã được xác nhận từ trước (bởi IPN trước đó hoặc Return URL)
        if (booking.getStatus() == BookingStatus.CONFIRMED || booking.getStatus() == BookingStatus.CHECKED_IN) {
            log.info("⚠️ [VnPay IPN] Đơn hàng {} đã được xác nhận thanh toán trước đó rồi.", bookingCode);
            return VnPayIpnResponse.orderAlreadyConfirmed(); // Trả mã 02
        }

        // BƯỚC 5: KIỂM TRA ĐỐI SOÁT SỐ TIỀN (AMOUNT RECONCILIATION)
        // Số tiền thanh toán phải khớp với tiền cọc hoặc tổng tiền phòng
        boolean isDepositMatch = booking.getDepositAmount() != null
                && paidAmount.compareTo(booking.getDepositAmount()) == 0;
        boolean isTotalMatch = booking.getTotalAmount() != null
                && paidAmount.compareTo(booking.getTotalAmount()) == 0;

        if (!isDepositMatch && !isTotalMatch) {
            log.error("❌ [VnPay IPN] Số tiền không khớp! Nhận từ VNPAY: {} VNĐ, Cọc cần thu: {} VNĐ, Tổng tiền: {} VNĐ",
                    paidAmount, booking.getDepositAmount(), booking.getTotalAmount());
            return VnPayIpnResponse.invalidAmount(); // Trả mã 04
        }

        // Xác định loại thanh toán (Cọc hay Trả đủ 100%)
        PaymentType paymentType = isTotalMatch ? PaymentType.FULL_PAYMENT : PaymentType.DEPOSIT;

        // BƯỚC 6: XỬ LÝ KẾT QUẢ GIAO DỊCH
        if ("00".equals(vnpResponseCode)) {
            // THANH TOÁN THÀNH CÔNG -> KÍCH HOẠT KHÓA PHÂN TÁN ĐỂ GIỮ PHÒNG VÀ ĐỔI TRẠNG THÁI
            log.info("✅ [VnPay IPN] Khách hàng thanh toán THÀNH CÔNG cho đơn: {}. Bắt đầu chốt phòng...", bookingCode);
            return executeSuccessfulPaymentInsideLock(booking, paidAmount, paymentType, vnpTransactionNo, bankCode);
        } else {
            // THANH TOÁN THẤT BẠI HOẶC KHÁCH BẤM HỦY TRÊN CỔNG VNPAY
            log.warn("⚠️ [VnPay IPN] Giao dịch không thành công. ResponseCode: {}, Mã đơn: {}", vnpResponseCode, bookingCode);
            recordFailedPayment(booking, paidAmount, paymentType, vnpTransactionNo, vnpResponseCode);
            return VnPayIpnResponse.success(); // Vẫn báo success cho VNPAY để họ dừng retry
        }
    }

    /**
     * Bọc logic chốt phòng bằng Redisson MultiLock để chống Overbooking
     */
    private VnPayIpnResponse executeSuccessfulPaymentInsideLock(
            Booking booking, BigDecimal paidAmount, PaymentType paymentType, String vnpTransactionNo, String bankCode
    ) {
        List<String> sortedRoomTypeIds = booking.getItems().stream()
                .map(BookingItem::getRoomTypeId)
                .sorted()
                .toList();

        List<RLock> lockList = sortedRoomTypeIds.stream()
                .map(id -> redissonClient.getLock("lock:roomtype:" + id))
                .toList();

        RedissonMultiLock multiLock = new RedissonMultiLock(lockList.toArray(new RLock[0]));

        try {
            boolean acquired = multiLock.tryLock(5, 10, TimeUnit.SECONDS);
            if (!acquired) {
                log.warn("[VnPay IPN] Tranh chấp phòng! Không thể lấy khóa phân tán cho đơn: {}", booking.getBookingCode());
                return VnPayIpnResponse.unknownError("Cannot acquire distributed lock");
            }

            // Gọi hàm Transactional độc lập bên trong
            return executeConfirmBookingInsideTransaction(booking, paidAmount, paymentType, vnpTransactionNo, bankCode);

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("[VnPay IPN] Lỗi gián đoạn khi nhận khóa phòng: {}", e.getMessage());
            return VnPayIpnResponse.unknownError("Interrupted");
        } finally {
            if (multiLock.isHeldByCurrentThread()) {
                multiLock.unlock();
            }
        }
    }

    /**
     * Tầng lưu DB: Lưu Payment, cập nhật Booking sang CONFIRMED và hủy đếm lùi
     */
    @Transactional
    public VnPayIpnResponse executeConfirmBookingInsideTransaction(
            Booking booking, BigDecimal paidAmount, PaymentType paymentType, String vnpTransactionNo, String bankCode
    ) {
        // 1. Kiểm tra lại quỹ phòng trống thực tế lần cuối
        List<BookingStatus> activeStatuses = List.of(BookingStatus.CONFIRMED, BookingStatus.CHECKED_IN);
        for (BookingItem item : booking.getItems()) {
            long totalPhysical = roomRepository.countByRoomTypeIdAndActiveTrueAndDeletedFalse(item.getRoomTypeId());
            long bookedCount = bookingItemRepository.countBookedRoomsByRoomTypeAndDateRange(
                    item.getRoomTypeId(), activeStatuses, booking.getCheckInDate(), booking.getCheckOutDate());

            if (totalPhysical - bookedCount <= 0) {
                log.error("CRITICAL: Đơn {} thanh toán thành công nhưng phòng đã bị bán hết cho khách khác!", booking.getBookingCode());
                // Chuyển sang xử lý hoàn tiền (Auto Refund Flow)
                recordSuccessfulPayment(booking, paidAmount, paymentType, vnpTransactionNo, bankCode);
                booking.setStatus(BookingStatus.CANCELLED);
                booking.setCancelReason("Hết phòng - Hệ thống sẽ tự động hoàn tiền giao dịch " + vnpTransactionNo);
                bookingRepository.save(booking);
                return VnPayIpnResponse.success();
            }
        }

        // 2. Ghi nhận bản ghi thanh toán thành công
        recordSuccessfulPayment(booking, paidAmount, paymentType, vnpTransactionNo, bankCode);

        // 3. Đổi trạng thái Booking sang CONFIRMED
        booking.setStatus(BookingStatus.CONFIRMED);
        BigDecimal currentDeposit = booking.getDepositAmount() != null ? booking.getDepositAmount() : BigDecimal.ZERO;
        booking.setDepositAmount(currentDeposit.add(paidAmount));
        bookingRepository.save(booking);

        log.info("🎉 [VnPay IPN] Hoàn tất xác nhận đơn hàng: {}. Trạng thái -> CONFIRMED", booking.getBookingCode());
        return VnPayIpnResponse.success(); // Trả mã 00: Confirm Success
    }

    /**
     * Ghi nhận lịch sử giao dịch Payment thành công
     */
    private void recordSuccessfulPayment(Booking booking, BigDecimal amount, PaymentType type, String vnpTxnNo, String bankCode) {
        Payment payment = new Payment();
        payment.setBookingId(booking.getId());
        payment.setPaymentCode("VNP-" + (vnpTxnNo != null ? vnpTxnNo : UUID.randomUUID().toString().substring(0, 8)));
        payment.setAmount(amount);
        payment.setPaymentMethod(PaymentMethod.VN_PAY);
        payment.setPaymentType(type);
        payment.setPaymentStatus(PaymentStatus.COMPLETED);
        payment.setNote(String.format("Thanh toan VNPAY thanh cong qua ngan hang: %s (Ma GD VNPAY: %s)", bankCode, vnpTxnNo));
        paymentRepository.save(payment);
    }

    /**
     * Ghi nhận lịch sử giao dịch Payment thất bại (Audit Trail)
     */
    private void recordFailedPayment(Booking booking, BigDecimal amount, PaymentType type, String vnpTxnNo, String responseCode) {
        Payment payment = new Payment();
        payment.setBookingId(booking.getId());
        payment.setPaymentCode("VNP-FAIL-" + UUID.randomUUID().toString().substring(0, 8));
        payment.setAmount(amount);
        payment.setPaymentMethod(PaymentMethod.VN_PAY);
        payment.setPaymentType(type);
        payment.setPaymentStatus(PaymentStatus.FAILED);
        payment.setNote(String.format("Khach hang huy hoac thanh toan that bai tren VNPAY (Ma loi: %s)", responseCode));
        paymentRepository.save(payment);
    }

    @Override
    public VnPayCallbackResponse processVnPayReturn(Map<String, String> vnpParams) {
        log.info("[VnPay Return] Nhận kết quả điều hướng trình duyệt từ VNPAY: {}", vnpParams);

        String vnpSecureHash = vnpParams.get("vnp_SecureHash");
        boolean isValidSignature = VnPayUtil.verifySignature(vnpParams, vnpSecureHash, vnPayConfig.getHashSecret());

        if (!isValidSignature)
        {
            log.error("❌ [VnPay Return] Chữ ký số không hợp lệ! Khách hàng hoặc bên thứ 3 can thiệp URL.");
            return VnPayCallbackResponse.builder()
                    .success(false)
                    .message("Chữ ký giao dịch không hợp lệ! Vui lòng không thay đổi tham số đường dẫn.")
                    .build();
        }
        String vnpTxnRef = vnpParams.get("vnp_TxnRef");
        if (vnpTxnRef == null || !vnpTxnRef.contains("_"))
        {
            return VnPayCallbackResponse.builder()
                    .success(false)
                    .message("Chữ ký giao dịch không hợp lệ! Vui lòng không thay đổi tham số đường dẫn.")
                    .build();
        }

        String bookingCode = vnpTxnRef.split("_")[0];
        String vnpResponseCode = vnpParams.get("vnp_ResponseCode");
        String vnpTransactionNo = vnpParams.get("vnp_TransactionNo");
        String bankCode = vnpParams.get("vnp_BankCode");

        long vnpAmountLong = Long.parseLong(vnpParams.getOrDefault("vnp_Amount", "0"));

        BigDecimal paidAmount = BigDecimal.valueOf(vnpAmountLong).divide(BigDecimal.valueOf(100));

        Booking booking = bookingRepository.findByBookingCodeAndDeletedFalse(bookingCode)
                .orElse(null);
        if (booking == null)
        {
            return VnPayCallbackResponse.builder()
                    .success(false)
                    .bookingCode(bookingCode)
                    .message("Không tìm thấy thông tin đơn đặt phòng tương ứng!")
                    .build();
        }

        if ("00".equals(vnpResponseCode))
        {
            if (booking.getStatus() == BookingStatus.PENDING)
            {
                log.info("⚡ [VnPay Return] IPN chưa cập nhật kịp, Return URL chủ động chốt đơn cho khách: {}", bookingCode);
                PaymentType paymentType = (booking.getTotalAmount() != null && paidAmount.compareTo(booking.getTotalAmount()) == 0)
                        ? PaymentType.FULL_PAYMENT : PaymentType.DEPOSIT;
                executeSuccessfulPaymentInsideLock(booking, paidAmount, paymentType, vnpTransactionNo, bankCode);
            }
            return VnPayCallbackResponse.builder()
                    .success(true)
                    .bookingCode(bookingCode)
                    .transactionNo(vnpTransactionNo)
                    .amount(paidAmount)
                    .bankCode(bankCode)
                    .message("Thanh toán thành công! Đơn đặt phòng của quý khách đã được xác nhận.")
                    .build();
        }
        else
        {
            String friendlyMessage = getFriendlyVnPayErrorMessage(vnpResponseCode);
            log.warn(" [VnPay Return] Khách hàng thanh toán không thành công. Mã lỗi: {}, Đơn: {}", vnpResponseCode, bookingCode);

            return VnPayCallbackResponse.builder()
                    .success(false)
                    .bookingCode(bookingCode)
                    .transactionNo(vnpTransactionNo)
                    .amount(paidAmount)
                    .bankCode(bankCode)
                    .message(friendlyMessage)
                    .build();
        }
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
