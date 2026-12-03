package com.hotelhub.billing.service;

import com.hotelhub.billing.domain.Payment;
import com.hotelhub.billing.dto.request.WalletTopUpRequest;
import com.hotelhub.billing.dto.response.VnPayExecutionResult;
import com.hotelhub.billing.dto.response.VnPayPaymentUrlResponse;
import com.hotelhub.billing.dto.response.WalletSummaryResponse;
import com.hotelhub.billing.dto.response.WalletTransactionResponse;
import com.hotelhub.billing.enums.PaymentType;
import com.hotelhub.common.response.PageResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;

public interface WalletService {

    /**
     * Lấy thông tin tổng quan Ví HotelHub của tài khoản đang đăng nhập (tự trả số dư 0 nếu chưa từng tạo ví)
     */
    WalletSummaryResponse getMyWallet(String userId);

    /**
     * Lấy lịch sử biến động số dư ví có phân trang của tài khoản đang đăng nhập
     */
    PageResponse<WalletTransactionResponse> getMyWalletTransactions(String userId, Pageable pageable);

    /**
     * Khởi tạo liên kết VNPAY để nạp tiền vào Ví HotelHub của khách hàng đang đăng nhập
     */
    VnPayPaymentUrlResponse createTopUpVnPayUrl(String userId, WalletTopUpRequest request, HttpServletRequest httpRequest);

    /**
     * Xử lý callback từ VNPAY (IPN / Return URL) cho giao dịch nạp ví (vnp_TxnRef bắt đầu bằng WTOP-)
     */
    VnPayExecutionResult completeTopUpFromVnPay(
            String txnRef,
            BigDecimal paidAmount,
            String vnpResponseCode,
            String vnpTransactionNo,
            String bankCode
    );

    /**
     * Trừ số dư Ví HotelHub để thanh toán cọc / toàn bộ / tất toán cho một đơn đặt phòng.
     * Đồng thời ghi nhận bản ghi Payment (COMPLETED, WALLET) và WalletTransaction (BOOKING_PAYMENT).
     */
    Payment debitForBooking(
            String guestId,
            String bookingId,
            String bookingCode,
            BigDecimal amount,
            PaymentType paymentType,
            String note
    );

    /**
     * Hoàn tiền cọc / hủy phòng trực tiếp vào Ví HotelHub của khách.
     * Đồng thời ghi nhận bản ghi Payment (COMPLETED, WALLET, REFUND) và WalletTransaction (BOOKING_REFUND).
     */
    Payment creditRefundForBooking(
            String guestId,
            String bookingId,
            String bookingCode,
            BigDecimal refundAmount,
            String reason
    );
}
