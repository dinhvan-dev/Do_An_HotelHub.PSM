package com.hotelhub.billing.service;

import com.hotelhub.billing.config.VnPayConfig;
import com.hotelhub.billing.constant.BillingConstants;
import com.hotelhub.billing.domain.BookingCharge;
import com.hotelhub.billing.domain.Payment;
import com.hotelhub.billing.dto.request.VnPayPaymentUrlRequest;
import com.hotelhub.billing.dto.response.VnPayCallbackResponse;
import com.hotelhub.billing.dto.response.VnPayExecutionResult;
import com.hotelhub.billing.dto.response.VnPayIpnResponse;
import com.hotelhub.billing.dto.response.VnPayPaymentUrlResponse;
import com.hotelhub.billing.enums.ChargeType;
import com.hotelhub.billing.enums.PaymentMethod;
import com.hotelhub.billing.enums.PaymentStatus;
import com.hotelhub.billing.enums.PaymentType;
import com.hotelhub.billing.exception.BillingErrorCode;
import com.hotelhub.billing.repository.BookingChargeRepository;
import com.hotelhub.billing.repository.PaymentRepository;
import com.hotelhub.billing.util.VnPayUtil;
import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.BookingItem;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.dto.request.CheckOutRequest;
import com.hotelhub.booking.repository.BookingItemRepository;
import com.hotelhub.booking.repository.BookingRepository;
import com.hotelhub.booking.service.BookingService;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.guest.domain.Guest;
import com.hotelhub.guest.repository.GuestRepository;
import com.hotelhub.property.domain.RoomStatus;
import com.hotelhub.property.repository.RoomRepository;
import com.hotelhub.security.domain.CustomUserDetails;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.RedissonMultiLock;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Dịch vụ chuyên trách tích hợp cổng thanh toán VNPAY:
 * - Khởi tạo URL thanh toán có chữ ký HMAC-SHA512
 * - Xử lý Webhook IPN và Return URL với Redisson MultiLock chống Overbooking
 * - Đối soát số tiền cọc / tất toán và tự động tạo lệnh hoàn tiền khi hết phòng hoặc quá hạn
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VnPayServiceImpl {

    private final BookingRepository bookingRepository;
    private final BookingChargeRepository bookingChargeRepository;
    private final PaymentRepository paymentRepository;
    private final GuestRepository guestRepository;
    private final RoomRepository roomRepository;
    private final BookingItemRepository bookingItemRepository;
    private final RedissonClient redissonClient;
    private final VnPayConfig vnPayConfig;
    private final TransactionTemplate transactionTemplate;
    private final WalletService walletService;
    private final ObjectProvider<BookingService> bookingService;

    private enum VnPayConfirmOutcome {
        CONFIRMED,
        ALREADY_CONFIRMED,
        CANCELLED_OUT_OF_ROOM,
        CANCELLED_BY_EXPIRATION,
        LOCK_FAILED
    }

    @Transactional
    public VnPayPaymentUrlResponse createVnPayPaymentUrl(VnPayPaymentUrlRequest request, HttpServletRequest httpRequest) {
        log.info("[VnPay] Khởi tạo URL thanh toán cho đơn: {}, Hình thức: {}",
                request.getBookingCode(), request.getPaymentType());

        // BƯỚC 0: Kiểm tra cấu hình VNPAY trước khi tạo giao dịch để tránh đẩy URL thiếu TmnCode/HashSecret
        if (vnPayConfig.getTmnCode() == null || vnPayConfig.getTmnCode().isBlank()
                || vnPayConfig.getHashSecret() == null || vnPayConfig.getHashSecret().isBlank()) {
            log.error("[VnPay] Thiếu cấu hình VNPAY_TMN_CODE hoặc VNPAY_HASH_SECRET!");
            throw new BusinessException(BillingErrorCode.VNPAY_CONFIG_MISSING);
        }

        // BƯỚC 1: Tìm kiếm đơn đặt phòng
        if (request.isCheckout()) {
            requireCheckoutPermission();
            if (request.getPaymentType() != PaymentType.SETTLEMENT) {
                throw new BusinessException(BillingErrorCode.INVALID_PAYMENT_METHOD,
                        "Trả phòng qua VNPAY yêu cầu tất toán số dư hóa đơn.");
            }
        }
        var bookingLookup = request.getPaymentType() == PaymentType.SETTLEMENT
                ? bookingRepository.findByBookingCodeForUpdate(request.getBookingCode())
                : bookingRepository.findByBookingCodeAndDeletedFalse(request.getBookingCode());
        Booking booking = bookingLookup
                .orElseThrow(() -> new BusinessException(BillingErrorCode.BOOKING_NOT_FOUND,
                        "Không tìm thấy đơn đặt phòng: " + request.getBookingCode()));

        // BƯỚC 1.5: Kiểm tra quyền sở hữu khi người gọi là tài khoản GUEST (không có quyền nhân viên)
        enforceBookingPaymentAccess(booking);
        if (request.isCheckout()) {
            bookingService.getObject().validateCheckoutForSettlement(booking.getId());
        }

        // BƯỚC 2: Kiểm tra tính hợp lệ của trạng thái đơn theo từng loại thanh toán
        if (booking.getStatus() == BookingStatus.CANCELLED) {
            log.warn("[VnPay] Đơn {} đã bị hủy, không thể tiếp tục thanh toán!", booking.getBookingCode());
            throw new BusinessException(BillingErrorCode.CANNOT_ADD_CHARGE_TO_COMPLETED_BOOKING,
                    "Đơn đặt phòng này đã bị hủy do quá hạn giữ chỗ hoặc yêu cầu của khách!");
        }
        PaymentType paymentType = request.getPaymentType();
        if (paymentType == PaymentType.DEPOSIT || paymentType == PaymentType.FULL_PAYMENT) {
            if (booking.getStatus() != BookingStatus.PENDING) {
                log.warn("[VnPay] Đơn {} ở trạng thái {} không thể thanh toán cọc!", booking.getBookingCode(), booking.getStatus());
                throw new BusinessException(BillingErrorCode.BILL_ALREADY_SETTLED,
                        "Đơn đặt phòng này đã được xác nhận hoặc thanh toán trước đó!");
            }
        } else if (paymentType == PaymentType.SETTLEMENT) {
            if (booking.getStatus() != BookingStatus.CONFIRMED && booking.getStatus() != BookingStatus.CHECKED_IN) {
                log.warn("[VnPay] Đơn {} ở trạng thái {} không thể tất toán!", booking.getBookingCode(), booking.getStatus());
                throw new BusinessException(BillingErrorCode.INVALID_CHARGE_AMOUNT,
                        "Chỉ có thể thanh toán số dư cho đơn đã xác nhận hoặc đang lưu trú!");
            }
            if (paymentRepository.existsPendingVnPaySettlement(
                    booking.getId(), Instant.now().minusSeconds(BillingConstants.PAYMENT_TIMEOUT_MINUTES * 60L))) {
                throw new BusinessException(BillingErrorCode.SETTLEMENT_PENDING);
            }
        } else {
            throw new BusinessException(BillingErrorCode.INVALID_PAYMENT_METHOD,
                    "Loại thanh toán không được hỗ trợ qua VNPAY!");
        }

        // BƯỚC 3: Xác định số tiền giao dịch chính xác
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
        } else {
            ensureRoomCharge(booking);
            BigDecimal totalCharges = bookingChargeRepository.sumAmountByBookingId(booking.getId());
            BigDecimal netPaid = paymentRepository.sumNetPaidAmountByBookingId(booking.getBookingId());
            BigDecimal balance = totalCharges.subtract(netPaid);
            if (balance.compareTo(BigDecimal.ZERO) <= 0) {
                log.warn("[VnPay] Đơn {} đã tất toán xong, không còn dư nợ!", booking.getBookingCode());
                throw new BusinessException(BillingErrorCode.BILL_ALREADY_SETTLED,
                        "Hóa đơn đã được thanh toán hết, không còn số dư cần thanh toán!");
            }
            paymentAmount = balance;
        }

        if (paymentAmount == null || paymentAmount.compareTo(BillingConstants.MIN_VNPAY_AMOUNT) < 0) {
            log.error("[VnPay] Số tiền thanh toán không hợp lệ: {} VND", paymentAmount);
            throw new BusinessException(BillingErrorCode.PAYMENT_AMOUNT_INVALID,
                    "Số tiền thanh toán tối thiểu là 5,000 VNĐ!");
        }

        // BƯỚC 4: Tạo phiên thanh toán chờ PENDING
        String vnpTxnRef = booking.getBookingCode() + "_" + System.currentTimeMillis()
                + (request.isCheckout() ? BillingConstants.VNPAY_CHECKOUT_REFERENCE_SUFFIX : "");

        Payment pendingPayment = new Payment();
        pendingPayment.setBookingId(booking.getId());
        pendingPayment.setPaymentCode(vnpTxnRef);
        pendingPayment.setAmount(paymentAmount);
        pendingPayment.setPaymentMethod(PaymentMethod.VN_PAY);
        pendingPayment.setPaymentType(request.getPaymentType());
        pendingPayment.setPaymentStatus(PaymentStatus.PENDING);
        pendingPayment.setNote("Khởi tạo phiên thanh toán VNPAY (Hết hạn sau " + BillingConstants.PAYMENT_TIMEOUT_MINUTES + " phút)");
        paymentRepository.save(pendingPayment);
        log.info("[VnPay] Đã lưu phiên thanh toán chờ PENDING: {} cho đơn: {}", vnpTxnRef, booking.getBookingCode());

        long vnpAmount = paymentAmount.multiply(BigDecimal.valueOf(100)).longValue();
        String clientIp = VnPayUtil.getIpAddress(httpRequest);

        // BƯỚC 5: Lắp ghép tham số VNPAY
        Map<String, String> vnpParams = new HashMap<>();
        vnpParams.put("vnp_Version", vnPayConfig.getVersion());
        vnpParams.put("vnp_Command", vnPayConfig.getCommand());
        vnpParams.put("vnp_TmnCode", vnPayConfig.getTmnCode().trim());
        vnpParams.put("vnp_Amount", String.valueOf(vnpAmount));
        vnpParams.put("vnp_CurrCode", "VND");
        vnpParams.put("vnp_TxnRef", vnpTxnRef);

        String orderInfoDesc = switch (paymentType) {
            case FULL_PAYMENT -> "Thanh toan toan bo don ";
            case DEPOSIT -> "Thanh toan coc don ";
            case SETTLEMENT -> "Thanh toan tat toan don ";
            default -> "Thanh toan don ";
        } + booking.getBookingCode();
        vnpParams.put("vnp_OrderInfo", orderInfoDesc);

        vnpParams.put("vnp_OrderType", vnPayConfig.getOrderType());
        vnpParams.put("vnp_Locale", "vn");
        vnpParams.put("vnp_ReturnUrl", vnPayConfig.getReturnUrl());
        vnpParams.put("vnp_IpAddr", clientIp);
        vnpParams.put("vnp_CreateDate", VnPayConfig.getCurrentDateStr());
        vnpParams.put("vnp_ExpireDate", VnPayConfig.getExpireDateStr(BillingConstants.PAYMENT_TIMEOUT_MINUTES));

        if (request.getBankCode() != null && !request.getBankCode().isBlank()) {
            vnpParams.put("vnp_BankCode", request.getBankCode().trim());
        }

        // BƯỚC 6: Ký HMAC-SHA512 và trả về URL
        String paymentUrl = VnPayUtil.buildPaymentUrl(
                vnPayConfig.getPaymentUrl(),
                vnpParams,
                vnPayConfig.getHashSecret().trim()
        );

        log.info("[VnPay] Tạo URL thanh toán thành công cho đơn: {}. Số tiền: {} VND. TxnRef: {}",
                booking.getBookingCode(), paymentAmount, vnpTxnRef);

        return VnPayPaymentUrlResponse.builder()
                .paymentUrl(paymentUrl)
                .bookingCode(booking.getBookingCode())
                .amount(paymentAmount)
                .paymentType(request.getPaymentType())
                .build();
    }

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
                .walletTopUp(result.isWalletTopUp())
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

    private void requireCheckoutPermission() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        List<String> checkoutRoles = List.of("ROLE_ADMIN", "ROLE_MANAGER", "ROLE_RECEPTIONIST");
        if (auth == null || !auth.isAuthenticated()
                || auth.getAuthorities().stream().noneMatch(authority -> checkoutRoles.contains(authority.getAuthority()))) {
            throw new AccessDeniedException("Bạn không có quyền tất toán và trả phòng");
        }
    }

    private VnPayConfirmOutcome executeSuccessfulPaymentInsideLock(Booking booking, BigDecimal paidAmount,
                                                                   PaymentType paymentType, String vnpTxnRef,
                                                                   String vnpTransactionNo, String bankCode) {
        List<String> sortedRoomTypeIds = booking.getItems().stream()
                .map(BookingItem::getRoomTypeId)
                .distinct()
                .sorted()
                .toList();

        List<RLock> lockList = sortedRoomTypeIds.stream()
                .map(id -> redissonClient.getLock("lock:roomtype:" + id))
                .toList();

        RedissonMultiLock multiLock = new RedissonMultiLock(lockList.toArray(new RLock[0]));
        String paymentCode = BillingConstants.PREFIX_VNPAY + vnpTransactionNo;

        try {
            boolean acquired = multiLock.tryLock(5, 10, TimeUnit.SECONDS);
            if (!acquired) {
                log.warn("[VnPay IPN] Không thể lấy khóa phân tán cho đơn: {}", booking.getBookingCode());
                return VnPayConfirmOutcome.LOCK_FAILED;
            }

            return transactionTemplate.execute(status -> {
                if (paymentRepository.existsByPaymentCodeAndDeletedFalse(paymentCode)) {
                    log.info("[VnPay IPN] Giao dịch {} đã được luồng khác xác nhận rồi. Bỏ qua!", paymentCode);
                    return VnPayConfirmOutcome.ALREADY_CONFIRMED;
                }

                Booking freshBooking = bookingRepository.findByIdWithItems(booking.getId())
                        .orElseThrow(() -> new BusinessException(BillingErrorCode.BOOKING_NOT_FOUND));

                if (freshBooking.getStatus() == BookingStatus.CONFIRMED) {
                    return VnPayConfirmOutcome.ALREADY_CONFIRMED;
                }

                if (freshBooking.getStatus() == BookingStatus.CANCELLED) {
                    recordSuccessfulPayment(freshBooking, paidAmount, paymentType, vnpTxnRef, vnpTransactionNo, bankCode);
                    triggerAutoRefund(freshBooking, paidAmount, vnpTransactionNo, "Đơn hàng đã bị hủy do quá hạn thanh toán");
                    return VnPayConfirmOutcome.CANCELLED_BY_EXPIRATION;
                }

                List<BookingStatus> activeStatuses = List.of(BookingStatus.CONFIRMED, BookingStatus.CHECKED_IN);
                Map<String, Long> requiredRoomPerType = freshBooking.getItems().stream()
                        .collect(Collectors.groupingBy(BookingItem::getRoomTypeId, Collectors.counting()));
                for (Map.Entry<String, Long> entry : requiredRoomPerType.entrySet()) {
                    String roomTypeId = entry.getKey();
                    long requiredCount = entry.getValue();

                    long totalPhysical = roomRepository.countByRoomTypeIdAndStatusNotAndActiveTrueAndDeletedFalse(
                            roomTypeId, RoomStatus.MAINTENANCE);
                    long bookedCount = bookingItemRepository.countBookedRoomsByRoomTypeAndDateRange(
                            roomTypeId, activeStatuses, freshBooking.getCheckInDate(), freshBooking.getCheckOutDate());

                    long available = totalPhysical - bookedCount;
                    if (available < requiredCount) {
                        log.error("CRITICAL: Đơn {} đã trả tiền nhưng hạng phòng {} hết phòng (còn {}, cần {})!",
                                freshBooking.getBookingCode(), roomTypeId, available, requiredCount);
                        recordSuccessfulPayment(freshBooking, paidAmount, paymentType, vnpTxnRef, vnpTransactionNo, bankCode);
                        triggerAutoRefund(freshBooking, paidAmount, vnpTransactionNo, "hết phòng trống thực tế");
                        freshBooking.setStatus(BookingStatus.CANCELLED);
                        freshBooking.setCancelledAt(Instant.now());
                        freshBooking.setCancelReason("Hết phòng - Hệ thống đã tự động hoàn tiền giao dịch " + vnpTransactionNo);
                        bookingRepository.save(freshBooking);
                        return VnPayConfirmOutcome.CANCELLED_OUT_OF_ROOM;
                    }
                }

                recordSuccessfulPayment(freshBooking, paidAmount, paymentType, vnpTxnRef, vnpTransactionNo, bankCode);
                freshBooking.setStatus(BookingStatus.CONFIRMED);
                bookingRepository.save(freshBooking);
                log.info("[VnPay IPN] Xác nhận đơn hàng thành công: {} -> CONFIRMED", freshBooking.getBookingCode());
                return VnPayConfirmOutcome.CONFIRMED;
            });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("[VnPay IPN] Luồng bị ngắt trong lúc chờ lấy khóa phòng: {}", e.getMessage());
            return VnPayConfirmOutcome.LOCK_FAILED;
        } finally {
            if (multiLock.isHeldByCurrentThread()) {
                multiLock.unlock();
            }
        }
    }

    private VnPayExecutionResult processVnPayPaymentCore(Map<String, String> vnpParams) {
        String vnpSecureHash = vnpParams.get("vnp_SecureHash");
        String hashSecret = vnPayConfig.getHashSecret() != null ? vnPayConfig.getHashSecret().trim() : null;
        boolean isValidSignature = VnPayUtil.verifySignature(vnpParams, vnpSecureHash, hashSecret);
        if (!isValidSignature) {
            log.error("[VnPay Core] Chữ ký số không hợp lệ!");
            return new VnPayExecutionResult(false, BillingConstants.VNP_CODE_INVALID_SIGNATURE,
                    "Chữ ký giao dịch không hợp lệ",
                    null, null, null, null, false);
        }

        String vnpTxnRef = vnpParams.get("vnp_TxnRef");
        if (vnpTxnRef == null || !vnpTxnRef.contains("_")) {
            log.error("[VnPay Core] Mã giao dịch vnp_TxnRef không đúng định dạng: {}", vnpTxnRef);
            return new VnPayExecutionResult(false, BillingConstants.VNP_CODE_ORDER_NOT_FOUND,
                    "Mã giao dịch không đúng định dạng",
                    null, null, null, null, false);
        }

        String bookingCode = vnpTxnRef.split("_")[0];
        String vnpResponseCode = vnpParams.get("vnp_ResponseCode");
        String vnpTransactionNo = vnpParams.get("vnp_TransactionNo");
        String bankCode = vnpParams.get("vnp_BankCode");
        long vnpAmountLong;
        try {
            vnpAmountLong = Long.parseLong(vnpParams.getOrDefault("vnp_Amount", "0"));
        } catch (NumberFormatException ex) {
            log.error("[VnPay Core] Tham số vnp_Amount không hợp lệ: {}", vnpParams.get("vnp_Amount"));
            return new VnPayExecutionResult(false, BillingConstants.VNP_CODE_INVALID_AMOUNT,
                    "Số tiền giao dịch từ VNPAY không hợp lệ",
                    bookingCode, vnpTransactionNo, null, bankCode, false);
        }
        BigDecimal paidAmount = BigDecimal.valueOf(vnpAmountLong).divide(BigDecimal.valueOf(100));

        // NẠP TIỀN VÍ HOTELHUB (vnp_TxnRef có tiền tố WTOP-)
        if (vnpTxnRef.startsWith(BillingConstants.PREFIX_WALLET_TOPUP)) {
            return walletService.completeTopUpFromVnPay(
                    vnpTxnRef, paidAmount, vnpResponseCode, vnpTransactionNo, bankCode);
        }

        Booking booking = bookingRepository.findByBookingCodeAndDeletedFalse(bookingCode).orElse(null);
        if (booking == null) {
            log.warn("[VnPay Core] Không tìm thấy đơn hàng: {}", bookingCode);
            return new VnPayExecutionResult(false, BillingConstants.VNP_CODE_ORDER_NOT_FOUND,
                    "Không tìm thấy đơn đặt phòng tương ứng",
                    bookingCode, null, null, null, false);
        }

        if (vnpTxnRef.endsWith(BillingConstants.VNPAY_CHECKOUT_REFERENCE_SUFFIX)) {
            return processCheckoutSettlement(booking, vnpParams, vnpTxnRef, paidAmount);
        }

        String paymentCode = BillingConstants.PREFIX_VNPAY + vnpTransactionNo;
        if (paymentRepository.existsByPaymentCodeAndDeletedFalse(paymentCode)) {
            log.info("[VnPay Core] Giao dịch {} đã được ghi nhận trước đó.", paymentCode);
            return new VnPayExecutionResult(true, BillingConstants.VNP_CODE_ALREADY_CONFIRMED,
                    "Giao dịch đã được xác nhận trước đó",
                    bookingCode, vnpTransactionNo, paidAmount, bankCode, false);
        }

        Payment pendingPayment = paymentRepository.findByPaymentCodeAndDeletedFalse(vnpTxnRef).orElse(null);
        PaymentType currentPaymentType = (pendingPayment != null) ? pendingPayment.getPaymentType() : PaymentType.DEPOSIT;

        // XỬ LÝ THANH TOÁN TẤT TOÁN SỐ DƯ (SETTLEMENT)
        if (currentPaymentType == PaymentType.SETTLEMENT) {
            if (pendingPayment != null
                    && pendingPayment.getAmount() != null
                    && paidAmount.compareTo(pendingPayment.getAmount()) != 0) {
                log.error("[VnPay Core] Sai lệch số tiền tất toán! Nhận: {} VNĐ, Cần thu: {} VNĐ",
                        paidAmount, pendingPayment.getAmount());
                return new VnPayExecutionResult(false, BillingConstants.VNP_CODE_INVALID_AMOUNT,
                        "Số tiền thanh toán tất toán không khớp với phiên giao dịch!",
                        bookingCode, vnpTransactionNo, paidAmount, bankCode, false);
            }
            if (!BillingConstants.VNP_CODE_SUCCESS.equals(vnpResponseCode)) {
                transactionTemplate.executeWithoutResult(
                        s -> recordFailedPayment(booking, paidAmount, PaymentType.SETTLEMENT, vnpTxnRef, vnpResponseCode));
                return new VnPayExecutionResult(false, vnpResponseCode,
                        getFriendlyVnPayErrorMessage(vnpResponseCode),
                        bookingCode, vnpTransactionNo, paidAmount, bankCode, false);
            }
            transactionTemplate.executeWithoutResult(
                    s -> recordSuccessfulPayment(booking, paidAmount, PaymentType.SETTLEMENT, vnpTxnRef, vnpTransactionNo, bankCode));
            log.info("[VnPay IPN] Đã tất toán số dư nợ thành công cho đơn: {}. Số tiền: {} VNĐ", bookingCode, paidAmount);
            return new VnPayExecutionResult(true, BillingConstants.VNP_CODE_SUCCESS,
                    "Thanh toán số dư thành công! Hóa đơn đã được tất toán.",
                    bookingCode, vnpTransactionNo, paidAmount, bankCode, false);
        }

        if (booking.getStatus() == BookingStatus.CONFIRMED) {
            log.info("[VnPay Core] Đơn hàng {} đã ở trạng thái CONFIRMED trước đó.", bookingCode);
            return new VnPayExecutionResult(true, BillingConstants.VNP_CODE_ALREADY_CONFIRMED,
                    "Đơn đặt phòng đã được xác nhận trước đó",
                    bookingCode, vnpTransactionNo, paidAmount, bankCode, false);
        }

        if (booking.getStatus() == BookingStatus.CANCELLED) {
            log.warn("[VnPay Core] Đơn hàng {} đã bị HỦY nhưng nhận được thanh toán từ VNPAY! ResponseCode: {}",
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

        if (booking.getStatus() != BookingStatus.PENDING) {
            log.error("[VnPay Core] Đơn hàng {} ở trạng thái không thể nhận thanh toán cọc: {}",
                    bookingCode, booking.getStatus());
            return new VnPayExecutionResult(false, BillingConstants.VNP_CODE_UNKNOWN_ERROR,
                    "Trạng thái đơn hàng không hợp lệ để nhận thanh toán cọc: " + booking.getStatus(),
                    bookingCode, vnpTransactionNo, paidAmount, bankCode, false);
        }

        // Đối soát số tiền
        BigDecimal expectedDeposit = booking.getDepositAmount();
        if (expectedDeposit == null || expectedDeposit.compareTo(BigDecimal.ZERO) <= 0) {
            if (booking.getTotalAmount() != null) {
                expectedDeposit = booking.getTotalAmount()
                        .multiply(BillingConstants.DEFAULT_DEPOSIT_RATE)
                        .setScale(0, RoundingMode.HALF_UP);
            }
        }
        boolean isDepositMatch = expectedDeposit != null && paidAmount.compareTo(expectedDeposit) == 0;
        boolean isTotalMatch = booking.getTotalAmount() != null && paidAmount.compareTo(booking.getTotalAmount()) == 0;

        if (!isDepositMatch && !isTotalMatch) {
            log.error("[VnPay Core] Sai lệch số tiền! Nhận: {} VNĐ, Cọc cần thu: {} VNĐ, Tổng tiền: {} VNĐ",
                    paidAmount, booking.getDepositAmount(), booking.getTotalAmount());
            return new VnPayExecutionResult(false, BillingConstants.VNP_CODE_INVALID_AMOUNT,
                    "Số tiền thanh toán không khớp với đơn hàng!",
                    bookingCode, vnpTransactionNo, paidAmount, bankCode, false);
        }

        if (!BillingConstants.VNP_CODE_SUCCESS.equals(vnpResponseCode)) {
            log.warn("[VnPay Core] Giao dịch không thành công từ phía VNPay. Mã lỗi: {}", vnpResponseCode);
            PaymentType failPaymentType = isTotalMatch ? PaymentType.FULL_PAYMENT : PaymentType.DEPOSIT;
            transactionTemplate.executeWithoutResult(
                    s -> recordFailedPayment(booking, paidAmount, failPaymentType, vnpTxnRef, vnpResponseCode));
            return new VnPayExecutionResult(false, vnpResponseCode,
                    getFriendlyVnPayErrorMessage(vnpResponseCode),
                    bookingCode, vnpTransactionNo, paidAmount, bankCode, false);
        }

        PaymentType paymentType = isTotalMatch ? PaymentType.FULL_PAYMENT : PaymentType.DEPOSIT;
        VnPayConfirmOutcome outcome = executeSuccessfulPaymentInsideLock(
                booking, paidAmount, paymentType, vnpTxnRef, vnpTransactionNo, bankCode);

        return switch (outcome) {
            case CONFIRMED -> new VnPayExecutionResult(
                    true, BillingConstants.VNP_CODE_SUCCESS,
                    "Thanh toán thành công, đơn đặt phòng được xác nhận",
                    bookingCode, vnpTransactionNo, paidAmount, bankCode, false);
            case ALREADY_CONFIRMED -> new VnPayExecutionResult(
                    true, BillingConstants.VNP_CODE_ALREADY_CONFIRMED,
                    "Giao dịch đã được xác nhận trước đó.",
                    bookingCode, vnpTransactionNo, paidAmount, bankCode, false);
            case CANCELLED_OUT_OF_ROOM -> new VnPayExecutionResult(
                    false, BillingConstants.VNP_CODE_SUCCESS,
                    "Rất tiếc! Phòng đã được thanh toán bởi khách khác trong thời gian bạn giao dịch. Hệ thống sẽ tự động hoàn tiền giao dịch " + vnpTransactionNo,
                    bookingCode, vnpTransactionNo, paidAmount, bankCode, true);
            case CANCELLED_BY_EXPIRATION -> new VnPayExecutionResult(
                    false, BillingConstants.VNP_CODE_SUCCESS,
                    "Đơn đặt phòng đã bị hủy do quá thời gian thanh toán. Hệ thống sẽ tự động hoàn tiền giao dịch " + vnpTransactionNo,
                    bookingCode, vnpTransactionNo, paidAmount, bankCode, true);
            case LOCK_FAILED -> new VnPayExecutionResult(
                    false, BillingConstants.VNP_CODE_UNKNOWN_ERROR,
                    "Hệ thống đang xử lý đồng thời, vui lòng thử lại sau giây lát.",
                    bookingCode, vnpTransactionNo, paidAmount, bankCode, false);
        };
    }

    private void ensureRoomCharge(Booking booking) {
        String bookingId = booking.getId();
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

    private String getFriendlyVnPayErrorMessage(String responseCode) {
        if (responseCode == null) {
            return "Giao dịch không thành công.";
        }
        return switch (responseCode) {
            case "24" -> "Giao dịch không thành công do quý khách đã hủy thanh toán.";
            case "51" -> "Tài khoản của quý khách không đủ số dư để thực hiện giao dịch.";
            case "65" -> "Tài khoản của quý khách đã vượt quá hạn mức giao dịch trong ngày.";
            case "75" -> "Ngân hàng thanh toán đang bảo trì. Quý khách vui lòng thử lại sau.";
            case "79" -> "Giao dịch không thành công do quý khách nhập sai mật khẩu/mã OTP quá số lần quy định.";
            case "11" -> "Giao dịch đã hết hạn chờ thanh toán. Quý khách vui lòng thực hiện lại đơn mới.";
            default -> "Thanh toán không thành công (Mã lỗi VNPAY: " + responseCode + "). Quý khách vui lòng thử lại hoặc liên hệ lễ tân!";
        };
    }

    private VnPayExecutionResult processCheckoutSettlement(Booking booking, Map<String, String> params,
                                                            String reference, BigDecimal amount) {
        String bank = params.get("vnp_BankCode");
        String transactionNo = params.get("vnp_TransactionNo");
        String gatewayCode = params.get("vnp_ResponseCode");
        String transactionStatus = params.get("vnp_TransactionStatus");
        boolean paid = BillingConstants.VNP_CODE_SUCCESS.equals(gatewayCode)
                && BillingConstants.VNP_CODE_SUCCESS.equals(transactionStatus);
        String merchant = vnPayConfig.getTmnCode();
        if (merchant == null || !merchant.trim().equals(params.get("vnp_TmnCode"))
                || (paid && (transactionNo == null || !transactionNo.matches("[0-9]{1,15}") || transactionNo.equals("0")))) {
            return new VnPayExecutionResult(false, BillingConstants.VNP_CODE_ORDER_NOT_FOUND,
                    "Thông tin giao dịch VNPAY không khớp", booking.getBookingCode(), transactionNo, amount, bank, false);
        }

        String code = transactionTemplate.execute(transaction ->
                recordCheckoutSettlement(booking, reference, amount, transactionNo, bank, paid,
                        BillingConstants.VNP_CODE_SUCCESS.equals(gatewayCode) ? transactionStatus : gatewayCode));
        boolean accepted = BillingConstants.VNP_CODE_SUCCESS.equals(code) || BillingConstants.VNP_CODE_ALREADY_CONFIRMED.equals(code);
        if (!accepted || !paid) {
            String message = BillingConstants.VNP_CODE_INVALID_AMOUNT.equals(code)
                    ? "Số tiền thanh toán không khớp với phiên tất toán"
                    : accepted ? "VNPAY chưa xác nhận thanh toán thành công" : "Không tìm thấy phiên tất toán trả phòng";
            return new VnPayExecutionResult(false, code, message, booking.getBookingCode(), transactionNo, amount, bank, false);
        }

        // A confirmed gateway payment is recorded even if the local checkout needs to be retried.
        try {
            bookingService.getObject().checkOut(booking.getId(), new CheckOutRequest());
            return new VnPayExecutionResult(true, code, "Đã tất toán và trả phòng. Phiếu dọn đã chuyển đến Buồng phòng.",
                    booking.getBookingCode(), transactionNo, amount, bank, false);
        } catch (RuntimeException failure) {
            log.warn("[VnPay] Đã ghi nhận tiền nhưng chưa thể hoàn tất trả phòng cho đơn {}", booking.getBookingCode(), failure);
            return new VnPayExecutionResult(true, BillingConstants.VNP_CODE_UNKNOWN_ERROR,
                    "Đã ghi nhận tiền. Lễ tân cần kiểm tra lại bảng kê và trạng thái trả phòng.",
                    booking.getBookingCode(), transactionNo, amount, bank, false);
        }
    }

    private String recordCheckoutSettlement(Booking booking, String reference, BigDecimal amount,
                                            String transactionNo, String bank, boolean paid, String failureCode) {
        if (bookingRepository.findByIdForUpdate(booking.getId()).isEmpty()) {
            return BillingConstants.VNP_CODE_ORDER_NOT_FOUND;
        }
        if (paid) {
            var recorded = paymentRepository.findByPaymentCodeAndDeletedFalse(BillingConstants.PREFIX_VNPAY + transactionNo);
            if (recorded.isPresent()) {
                Payment payment = recorded.get();
                return isCheckoutPaymentFor(booking, payment) && payment.getPaymentStatus() == PaymentStatus.COMPLETED
                        && payment.getAmount().compareTo(amount) == 0
                        ? BillingConstants.VNP_CODE_ALREADY_CONFIRMED : BillingConstants.VNP_CODE_ORDER_NOT_FOUND;
            }
        }

        Payment payment = paymentRepository.findByPaymentCodeAndDeletedFalse(reference).orElse(null);
        if (payment == null || !isCheckoutPaymentFor(booking, payment)) {
            return BillingConstants.VNP_CODE_ORDER_NOT_FOUND;
        }
        if (payment.getAmount().compareTo(amount) != 0) {
            return BillingConstants.VNP_CODE_INVALID_AMOUNT;
        }
        if (paid) {
            recordSuccessfulPayment(booking, amount, PaymentType.SETTLEMENT, reference, transactionNo, bank);
        } else if (payment.getPaymentStatus() == PaymentStatus.PENDING) {
            recordFailedPayment(booking, amount, PaymentType.SETTLEMENT, reference, failureCode);
        }
        return BillingConstants.VNP_CODE_SUCCESS;
    }

    private boolean isCheckoutPaymentFor(Booking booking, Payment payment) {
        return booking.getId().equals(payment.getBookingId())
                && payment.getPaymentMethod() == PaymentMethod.VN_PAY && payment.getPaymentType() == PaymentType.SETTLEMENT;
    }

    private void recordSuccessfulPayment(Booking booking, BigDecimal amount, PaymentType type,
                                         String vnpTxnRef, String vnpTxnNo, String bankCode) {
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

        if (vnpTxnNo != null && !vnpTxnNo.isBlank()) {
            payment.setPaymentCode(BillingConstants.PREFIX_VNPAY + vnpTxnNo);
        }
        payment.setAmount(amount);
        payment.setPaymentStatus(PaymentStatus.COMPLETED);
        payment.setNote(String.format("Thanh toán VNPAY thành công qua ngân hàng: %s (Mã GD VNPAY: %s, Phiên: %s)", bankCode, vnpTxnNo, vnpTxnRef));
        paymentRepository.save(payment);
    }

    private void recordFailedPayment(Booking booking, BigDecimal amount, PaymentType type,
                                     String vnpTxnRef, String responseCode) {
        Payment payment = null;
        if (vnpTxnRef != null) {
            payment = paymentRepository.findByPaymentCodeAndDeletedFalse(vnpTxnRef).orElse(null);
        }

        if (payment == null) {
            payment = new Payment();
            payment.setBookingId(booking.getId());
            payment.setPaymentCode(BillingConstants.PREFIX_VNPAY_FAILED + UUID.randomUUID().toString().substring(0, 8));
            payment.setPaymentMethod(PaymentMethod.VN_PAY);
            payment.setPaymentType(type);
        }
        payment.setAmount(amount);
        payment.setPaymentStatus(PaymentStatus.FAILED);
        payment.setNote(String.format("Khách hàng hủy hoặc thanh toán thất bại trên VNPAY (Mã lỗi: %s)", responseCode));
        paymentRepository.save(payment);
    }

    private void triggerAutoRefund(Booking booking, BigDecimal amount, String vnpTransactionNo, String reason) {
        try {
            walletService.creditRefundForBooking(
                    booking.getGuestId(),
                    booking.getId(),
                    booking.getBookingCode(),
                    amount,
                    String.format("Tự động hoàn vào Ví HotelHub do %s (Mã GD VNPAY: %s)", reason, vnpTransactionNo)
            );
            log.info("[Auto Refund] Đã hoàn trực tiếp {} VNĐ vào Ví HotelHub cho đơn {}",
                    amount, booking.getBookingCode());
        } catch (Exception ex) {
            log.error("[Auto Refund] Không thể hoàn tự động vào Ví cho đơn {}, ghi nhận lệnh PENDING: {}",
                    booking.getBookingCode(), ex.getMessage());
            String refundCode = BillingConstants.PREFIX_AUTO_REFUND + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
            Payment refundPayment = new Payment();
            refundPayment.setBookingId(booking.getId());
            refundPayment.setPaymentCode(refundCode);
            refundPayment.setAmount(amount);
            refundPayment.setPaymentMethod(PaymentMethod.VN_PAY);
            refundPayment.setPaymentType(PaymentType.REFUND);
            refundPayment.setPaymentStatus(PaymentStatus.PENDING);
            refundPayment.setNote(String.format("Lệnh hoàn tiền tự động do %s (Mã GD VNPAY: %s)", reason, vnpTransactionNo));
            paymentRepository.save(refundPayment);
        }
    }
}
