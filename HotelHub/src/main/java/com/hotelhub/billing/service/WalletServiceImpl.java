package com.hotelhub.billing.service;

import com.hotelhub.billing.config.VnPayConfig;
import com.hotelhub.billing.constant.BillingConstants;
import com.hotelhub.billing.domain.GuestWallet;
import com.hotelhub.billing.domain.Payment;
import com.hotelhub.billing.domain.WalletTransaction;
import com.hotelhub.billing.dto.request.WalletTopUpRequest;
import com.hotelhub.billing.dto.response.VnPayExecutionResult;
import com.hotelhub.billing.dto.response.VnPayPaymentUrlResponse;
import com.hotelhub.billing.dto.response.WalletSummaryResponse;
import com.hotelhub.billing.dto.response.WalletTransactionResponse;
import com.hotelhub.billing.enums.PaymentMethod;
import com.hotelhub.billing.enums.PaymentStatus;
import com.hotelhub.billing.enums.PaymentType;
import com.hotelhub.billing.enums.WalletTransactionStatus;
import com.hotelhub.billing.enums.WalletTransactionType;
import com.hotelhub.billing.exception.BillingErrorCode;
import com.hotelhub.billing.repository.GuestWalletRepository;
import com.hotelhub.billing.repository.PaymentRepository;
import com.hotelhub.billing.repository.PaymentSummaryProjection;
import com.hotelhub.billing.repository.WalletTransactionRepository;
import com.hotelhub.billing.util.VnPayUtil;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.common.response.PageResponse;
import com.hotelhub.guest.domain.Guest;
import com.hotelhub.guest.repository.GuestRepository;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class WalletServiceImpl implements WalletService {

    private final GuestWalletRepository walletRepository;
    private final WalletTransactionRepository walletTransactionRepository;
    private final GuestRepository guestRepository;
    private final PaymentRepository paymentRepository;
    private final RedissonClient redissonClient;
    private final TransactionTemplate transactionTemplate;
    private final VnPayConfig vnPayConfig;

    @Override
    public WalletSummaryResponse getMyWallet(String userId) {
        Guest linkedGuest = guestRepository.findByUserIdAndDeletedFalse(userId).orElse(null);
        String guestId = linkedGuest != null ? linkedGuest.getId() : null;

        GuestWallet wallet = findWallet(userId, guestId);
        if (wallet == null) {
            return WalletSummaryResponse.builder()
                    .walletId(null)
                    .userId(userId)
                    .guestId(guestId)
                    .balance(BigDecimal.ZERO)
                    .totalTopUp(BigDecimal.ZERO)
                    .totalRefunded(BigDecimal.ZERO)
                    .totalSpent(BigDecimal.ZERO)
                    .recentTransactions(List.of())
                    .build();
        }

        BigDecimal totalTopUp = safeAmount(walletTransactionRepository
                .sumCompletedAmountByWalletIdAndType(wallet.getId(), WalletTransactionType.TOP_UP));
        BigDecimal totalRefunded = safeAmount(walletTransactionRepository
                .sumCompletedAmountByWalletIdAndType(wallet.getId(), WalletTransactionType.BOOKING_REFUND));
        BigDecimal totalSpent = safeAmount(walletTransactionRepository
                .sumCompletedAmountByWalletIdAndType(wallet.getId(), WalletTransactionType.BOOKING_PAYMENT));

        List<WalletTransactionResponse> recent = walletTransactionRepository
                .findTop10ByWalletIdAndDeletedFalseOrderByCreatedAtDesc(wallet.getId())
                .stream()
                .map(this::toResponse)
                .toList();

        return WalletSummaryResponse.builder()
                .walletId(wallet.getId())
                .userId(wallet.getUserId() != null ? wallet.getUserId() : userId)
                .guestId(wallet.getGuestId() != null ? wallet.getGuestId() : guestId)
                .balance(safeAmount(wallet.getBalance()))
                .totalTopUp(totalTopUp)
                .totalRefunded(totalRefunded)
                .totalSpent(totalSpent)
                .recentTransactions(recent)
                .build();
    }

    @Override
    public PageResponse<WalletTransactionResponse> getMyWalletTransactions(String userId, Pageable pageable) {
        Guest linkedGuest = guestRepository.findByUserIdAndDeletedFalse(userId).orElse(null);
        String guestId = linkedGuest != null ? linkedGuest.getId() : null;

        GuestWallet wallet = findWallet(userId, guestId);
        if (wallet == null) {
            return PageResponse.from(Page.empty(pageable));
        }

        Page<WalletTransaction> page = walletTransactionRepository
                .findByWalletIdAndDeletedFalseOrderByCreatedAtDesc(wallet.getId(), pageable);
        List<WalletTransactionResponse> items = page.getContent().stream().map(this::toResponse).toList();
        return PageResponse.from(new PageImpl<>(items, pageable, page.getTotalElements()));
    }

    @Override
    @Transactional
    public VnPayPaymentUrlResponse createTopUpVnPayUrl(
            String userId,
            WalletTopUpRequest request,
            HttpServletRequest httpRequest
    ) {
        if (vnPayConfig.getTmnCode() == null || vnPayConfig.getTmnCode().isBlank()
                || vnPayConfig.getHashSecret() == null || vnPayConfig.getHashSecret().isBlank()) {
            throw new BusinessException(BillingErrorCode.VNPAY_CONFIG_MISSING);
        }

        BigDecimal amount = request.getAmount();
        if (amount == null
                || amount.compareTo(BillingConstants.MIN_WALLET_TOPUP_AMOUNT) < 0
                || amount.compareTo(BillingConstants.MAX_WALLET_TOPUP_AMOUNT) > 0) {
            throw new BusinessException(
                    BillingErrorCode.PAYMENT_AMOUNT_INVALID,
                    "Số tiền nạp ví phải từ 10,000 VNĐ đến 50,000,000 VNĐ"
            );
        }

        Guest linkedGuest = guestRepository.findByUserIdAndDeletedFalse(userId).orElse(null);
        String guestId = linkedGuest != null ? linkedGuest.getId() : null;
        GuestWallet wallet = getOrCreateWallet(userId, guestId);

        String shortRef = BillingConstants.PREFIX_WALLET_TOPUP
                + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String vnpTxnRef = shortRef + "_" + System.currentTimeMillis();

        WalletTransaction pendingTx = WalletTransaction.builder()
                .walletId(wallet.getId())
                .userId(wallet.getUserId())
                .guestId(wallet.getGuestId())
                .transactionCode(vnpTxnRef)
                .type(WalletTransactionType.TOP_UP)
                .status(WalletTransactionStatus.PENDING)
                .amount(amount)
                .balanceBefore(safeAmount(wallet.getBalance()))
                .balanceAfter(safeAmount(wallet.getBalance()))
                .referenceCode(shortRef)
                .description("Nạp tiền vào Ví HotelHub qua cổng VNPAY")
                .build();
        walletTransactionRepository.save(pendingTx);

        long vnpAmount = amount.multiply(BigDecimal.valueOf(100)).longValue();
        String clientIp = VnPayUtil.getIpAddress(httpRequest);

        Map<String, String> vnpParams = new HashMap<>();
        vnpParams.put("vnp_Version", vnPayConfig.getVersion());
        vnpParams.put("vnp_Command", vnPayConfig.getCommand());
        vnpParams.put("vnp_TmnCode", vnPayConfig.getTmnCode().trim());
        vnpParams.put("vnp_Amount", String.valueOf(vnpAmount));
        vnpParams.put("vnp_CurrCode", "VND");
        vnpParams.put("vnp_TxnRef", vnpTxnRef);
        vnpParams.put("vnp_OrderInfo", "Nap tien vi HotelHub " + shortRef);
        vnpParams.put("vnp_OrderType", vnPayConfig.getOrderType());
        vnpParams.put("vnp_Locale", "vn");
        vnpParams.put("vnp_ReturnUrl", vnPayConfig.getReturnUrl());
        vnpParams.put("vnp_IpAddr", clientIp);
        vnpParams.put("vnp_CreateDate", VnPayConfig.getCurrentDateStr());
        vnpParams.put("vnp_ExpireDate", VnPayConfig.getExpireDateStr(BillingConstants.PAYMENT_TIMEOUT_MINUTES));

        if (request.getBankCode() != null && !request.getBankCode().isBlank()) {
            vnpParams.put("vnp_BankCode", request.getBankCode().trim());
        }

        String paymentUrl = VnPayUtil.buildPaymentUrl(
                vnPayConfig.getPaymentUrl(),
                vnpParams,
                vnPayConfig.getHashSecret().trim()
        );

        log.info("[Wallet] Khởi tạo phiên nạp ví VNPAY {} số tiền {} VNĐ cho userId={}",
                vnpTxnRef, amount, userId);

        return VnPayPaymentUrlResponse.builder()
                .paymentUrl(paymentUrl)
                .bookingCode(shortRef)
                .amount(amount)
                .paymentType(PaymentType.DEPOSIT)
                .build();
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public VnPayExecutionResult completeTopUpFromVnPay(
            String txnRef,
            BigDecimal paidAmount,
            String vnpResponseCode,
            String vnpTransactionNo,
            String bankCode
    ) {
        WalletTransaction existing = walletTransactionRepository
                .findByTransactionCodeAndDeletedFalse(txnRef)
                .orElse(null);

        String shortRef = txnRef != null && txnRef.contains("_") ? txnRef.split("_")[0] : txnRef;
        if (existing == null) {
            log.warn("[Wallet VNPAY] Không tìm thấy giao dịch nạp ví: {}", txnRef);
            return new VnPayExecutionResult(
                    false, BillingConstants.VNP_CODE_ORDER_NOT_FOUND,
                    "Không tìm thấy giao dịch nạp Ví HotelHub tương ứng",
                    shortRef, vnpTransactionNo, paidAmount, bankCode, false, true
            );
        }

        String lockKey = (existing.getUserId() != null || existing.getGuestId() != null)
                ? resolveLockKey(existing.getUserId(), existing.getGuestId())
                : "lock:wallet:" + existing.getWalletId();
        RLock lock = redissonClient.getLock(lockKey);
        try {
            if (!lock.tryLock(5, 10, TimeUnit.SECONDS)) {
                return new VnPayExecutionResult(
                        false, BillingConstants.VNP_CODE_UNKNOWN_ERROR,
                        "Ví đang xử lý đồng thời, vui lòng tải lại sau giây lát.",
                        shortRef, vnpTransactionNo, paidAmount, bankCode, false, true
                );
            }

            return transactionTemplate.execute(status -> {
                WalletTransaction tx = walletTransactionRepository
                        .findByTransactionCodeAndDeletedFalse(txnRef)
                        .orElseThrow(() -> new BusinessException(BillingErrorCode.WALLET_TOPUP_NOT_FOUND));

                if (tx.getStatus() == WalletTransactionStatus.COMPLETED) {
                    return new VnPayExecutionResult(
                            true, BillingConstants.VNP_CODE_ALREADY_CONFIRMED,
                            "Giao dịch nạp tiền vào Ví HotelHub đã được xác nhận trước đó.",
                            shortRef, vnpTransactionNo, paidAmount, bankCode, false, true
                    );
                }

                if (tx.getAmount() != null && paidAmount != null && tx.getAmount().compareTo(paidAmount) != 0) {
                    return new VnPayExecutionResult(
                            false, BillingConstants.VNP_CODE_INVALID_AMOUNT,
                            "Số tiền nạp ví không khớp với phiên giao dịch!",
                            shortRef, vnpTransactionNo, paidAmount, bankCode, false, true
                    );
                }

                if (!BillingConstants.VNP_CODE_SUCCESS.equals(vnpResponseCode)) {
                    tx.setStatus(WalletTransactionStatus.FAILED);
                    tx.setDescription("Nạp tiền ví qua VNPAY không thành công (Mã lỗi: " + vnpResponseCode + ")");
                    walletTransactionRepository.save(tx);
                    return new VnPayExecutionResult(
                            false, vnpResponseCode,
                            "Nạp tiền vào Ví HotelHub không thành công (Mã lỗi VNPAY: " + vnpResponseCode + ").",
                            shortRef, vnpTransactionNo, paidAmount, bankCode, false, true
                    );
                }

                GuestWallet wallet = walletRepository.findById(tx.getWalletId())
                        .orElseThrow(() -> new BusinessException(BillingErrorCode.WALLET_TOPUP_NOT_FOUND));

                BigDecimal before = safeAmount(wallet.getBalance());
                BigDecimal after = before.add(paidAmount);
                wallet.setBalance(after);
                walletRepository.save(wallet);

                tx.setStatus(WalletTransactionStatus.COMPLETED);
                tx.setBalanceBefore(before);
                tx.setBalanceAfter(after);
                if (vnpTransactionNo != null && !vnpTransactionNo.isBlank()) {
                    tx.setReferenceCode(vnpTransactionNo);
                }
                tx.setDescription(String.format(
                        "Nạp tiền vào Ví HotelHub qua VNPAY%s (Mã GD: %s)",
                        bankCode != null && !bankCode.isBlank() ? " (" + bankCode + ")" : "",
                        vnpTransactionNo != null ? vnpTransactionNo : shortRef
                ));
                walletTransactionRepository.save(tx);

                log.info("[Wallet VNPAY] Nạp ví thành công walletId={} +{} VNĐ ({} -> {})",
                        wallet.getId(), paidAmount, before, after);

                return new VnPayExecutionResult(
                        true, BillingConstants.VNP_CODE_SUCCESS,
                        "Nạp tiền vào Ví HotelHub thành công! Số dư mới đã được cập nhật.",
                        shortRef, vnpTransactionNo, paidAmount, bankCode, false, true
                );
            });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new VnPayExecutionResult(
                    false, BillingConstants.VNP_CODE_UNKNOWN_ERROR,
                    "Hệ thống đang bận, vui lòng thử lại sau giây lát.",
                    shortRef, vnpTransactionNo, paidAmount, bankCode, false, true
            );
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    @Override
    @Transactional
    public Payment debitForBooking(
            String guestId,
            String bookingId,
            String bookingCode,
            BigDecimal amount,
            PaymentType paymentType,
            String note
    ) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(BillingErrorCode.PAYMENT_AMOUNT_INVALID);
        }

        Guest guest = guestId != null ? guestRepository.findByIdAndDeletedFalse(guestId).orElse(null) : null;
        String userId = guest != null ? guest.getUserId() : null;
        String lockKey = resolveLockKey(userId, guestId);
        RLock lock = redissonClient.getLock(lockKey);
        boolean releaseInFinally = false;

        try {
            if (!lock.tryLock(5, TimeUnit.SECONDS)) {
                throw new BusinessException(BillingErrorCode.WALLET_LOCK_FAILED);
            }
            releaseInFinally = true;
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                // Booking may still roll back after this method returns.
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (lock.isHeldByCurrentThread()) lock.unlock();
                    }
                });
                releaseInFinally = false;
            }

            GuestWallet wallet = getOrCreateWallet(userId, guestId);
            BigDecimal before = safeAmount(wallet.getBalance());
            if (before.compareTo(amount) < 0) {
                throw new BusinessException(
                        BillingErrorCode.INSUFFICIENT_WALLET_BALANCE,
                        String.format(
                                "Số dư Ví HotelHub hiện tại (%s VNĐ) không đủ để thanh toán (%s VNĐ). Vui lòng nạp thêm vào Ví hoặc chọn phương thức khác.",
                                before.toPlainString(), amount.toPlainString()
                        )
                );
            }

            BigDecimal after = before.subtract(amount);
            wallet.setBalance(after);
            walletRepository.save(wallet);

            String txCode = BillingConstants.PREFIX_WALLET
                    + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

            WalletTransaction tx = WalletTransaction.builder()
                    .walletId(wallet.getId())
                    .userId(wallet.getUserId())
                    .guestId(wallet.getGuestId())
                    .transactionCode(txCode)
                    .type(WalletTransactionType.BOOKING_PAYMENT)
                    .status(WalletTransactionStatus.COMPLETED)
                    .amount(amount)
                    .balanceBefore(before)
                    .balanceAfter(after)
                    .referenceCode(bookingCode)
                    .description(note != null && !note.isBlank()
                            ? note
                            : "Thanh toán đơn đặt phòng " + bookingCode + " bằng Ví HotelHub")
                    .build();
            walletTransactionRepository.save(tx);

            Payment payment = new Payment();
            payment.setBookingId(bookingId);
            payment.setPaymentCode(txCode);
            payment.setAmount(amount);
            payment.setPaymentMethod(PaymentMethod.WALLET);
            payment.setPaymentType(paymentType != null ? paymentType : PaymentType.DEPOSIT);
            payment.setPaymentStatus(PaymentStatus.COMPLETED);
            payment.setNote(tx.getDescription());
            Payment savedPayment = paymentRepository.save(payment);

            log.info("[Wallet] Trừ ví thành công walletId={} booking={} -{} VNĐ ({} -> {})",
                    wallet.getId(), bookingCode, amount, before, after);
            return savedPayment;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(BillingErrorCode.WALLET_LOCK_FAILED);
        } finally {
            if (releaseInFinally && lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    @Override
    @Transactional
    public Payment creditRefundForBooking(
            String guestId,
            String bookingId,
            String bookingCode,
            BigDecimal refundAmount,
            String reason
    ) {
        if (refundAmount == null || refundAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(BillingErrorCode.PAYMENT_AMOUNT_INVALID);
        }

        Guest guest = guestId != null ? guestRepository.findByIdAndDeletedFalse(guestId).orElse(null) : null;
        String userId = guest != null ? guest.getUserId() : null;
        String lockKey = resolveLockKey(userId, guestId);
        RLock lock = redissonClient.getLock(lockKey);

        try {
            if (!lock.tryLock(5, 10, TimeUnit.SECONDS)) {
                throw new BusinessException(BillingErrorCode.WALLET_LOCK_FAILED);
            }

            // Đảm bảo không bao giờ hoàn vượt quá số tiền khách đã thực thanh toán cho đơn này
            PaymentSummaryProjection summary = paymentRepository.getPaymentSummaryByBookingId(bookingId);
            BigDecimal grossPaid = summary != null && summary.getGrossPaid() != null
                    ? summary.getGrossPaid() : BigDecimal.ZERO;
            BigDecimal alreadyRefunded = summary != null && summary.getTotalRefunded() != null
                    ? summary.getTotalRefunded() : BigDecimal.ZERO;
            BigDecimal maxRefundable = grossPaid.subtract(alreadyRefunded);

            if (maxRefundable.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException(
                        BillingErrorCode.PAYMENT_AMOUNT_INVALID,
                        "Đơn đặt phòng này chưa có giao dịch thực thu hoặc đã được hoàn tiền đầy đủ trước đó"
                );
            }
            if (refundAmount.compareTo(maxRefundable) > 0) {
                throw new BusinessException(
                        BillingErrorCode.PAYMENT_AMOUNT_INVALID,
                        "Số tiền hoàn (" + refundAmount + " VNĐ) vượt quá số tiền tối đa có thể hoàn (" + maxRefundable + " VNĐ)"
                );
            }

            GuestWallet wallet = getOrCreateWallet(userId, guestId);
            BigDecimal before = safeAmount(wallet.getBalance());
            BigDecimal after = before.add(refundAmount);
            wallet.setBalance(after);
            walletRepository.save(wallet);

            String refundCode = BillingConstants.PREFIX_WALLET_REFUND
                    + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
            String desc = "Hoàn tiền đơn " + bookingCode + " vào Ví HotelHub"
                    + (reason != null && !reason.isBlank() ? ": " + reason : "");

            WalletTransaction tx = WalletTransaction.builder()
                    .walletId(wallet.getId())
                    .userId(wallet.getUserId())
                    .guestId(wallet.getGuestId())
                    .transactionCode(refundCode)
                    .type(WalletTransactionType.BOOKING_REFUND)
                    .status(WalletTransactionStatus.COMPLETED)
                    .amount(refundAmount)
                    .balanceBefore(before)
                    .balanceAfter(after)
                    .referenceCode(bookingCode)
                    .description(desc)
                    .build();
            walletTransactionRepository.save(tx);

            Payment refundPayment = new Payment();
            refundPayment.setBookingId(bookingId);
            refundPayment.setPaymentCode(refundCode);
            refundPayment.setAmount(refundAmount);
            refundPayment.setPaymentMethod(PaymentMethod.WALLET);
            refundPayment.setPaymentType(PaymentType.REFUND);
            refundPayment.setPaymentStatus(PaymentStatus.COMPLETED);
            refundPayment.setNote(desc);
            Payment savedPayment = paymentRepository.save(refundPayment);

            log.info("[Wallet] Hoàn tiền vào ví thành công walletId={} booking={} +{} VNĐ ({} -> {})",
                    wallet.getId(), bookingCode, refundAmount, before, after);
            return savedPayment;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(BillingErrorCode.WALLET_LOCK_FAILED);
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    private GuestWallet findWallet(String userId, String guestId) {
        if (userId != null && !userId.isBlank()) {
            GuestWallet byUser = walletRepository.findByUserIdAndDeletedFalse(userId).orElse(null);
            if (byUser != null) {
                return byUser;
            }
        }
        if (guestId != null && !guestId.isBlank()) {
            return walletRepository.findByGuestIdAndDeletedFalse(guestId).orElse(null);
        }
        return null;
    }

    private GuestWallet getOrCreateWallet(String userId, String guestId) {
        GuestWallet byUser = (userId != null && !userId.isBlank())
                ? walletRepository.findByUserIdAndDeletedFalse(userId).orElse(null)
                : null;
        GuestWallet byGuest = (guestId != null && !guestId.isBlank())
                ? walletRepository.findByGuestIdAndDeletedFalse(guestId).orElse(null)
                : null;

        if (byUser != null) {
            if (byUser.getGuestId() == null && guestId != null && !guestId.isBlank() && byGuest == null) {
                byUser.setGuestId(guestId);
                return walletRepository.save(byUser);
            }
            return byUser;
        }
        if (byGuest != null) {
            if (byGuest.getUserId() == null && userId != null && !userId.isBlank()) {
                byGuest.setUserId(userId);
                return walletRepository.save(byGuest);
            }
            return byGuest;
        }

        GuestWallet created = GuestWallet.builder()
                .userId(userId)
                .guestId(guestId)
                .balance(BigDecimal.ZERO)
                .build();
        return walletRepository.save(created);
    }

    private String resolveLockKey(String userId, String guestId) {
        if (userId != null && !userId.isBlank()) {
            return "lock:wallet:user:" + userId;
        }
        return "lock:wallet:guest:" + guestId;
    }

    private BigDecimal safeAmount(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }

    private WalletTransactionResponse toResponse(WalletTransaction tx) {
        return WalletTransactionResponse.builder()
                .id(tx.getId())
                .transactionCode(tx.getTransactionCode())
                .type(tx.getType())
                .status(tx.getStatus())
                .amount(tx.getAmount())
                .balanceBefore(tx.getBalanceBefore())
                .balanceAfter(tx.getBalanceAfter())
                .referenceCode(tx.getReferenceCode())
                .description(tx.getDescription())
                .createdAt(tx.getCreatedAt())
                .build();
    }
}
