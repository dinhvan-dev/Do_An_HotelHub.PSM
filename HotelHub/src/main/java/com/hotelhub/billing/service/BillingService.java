package com.hotelhub.billing.service;

import com.hotelhub.billing.dto.request.*;
import com.hotelhub.billing.dto.response.*;

import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.dto.request.CheckOutRequest;
import jakarta.servlet.http.HttpServletRequest;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

public interface BillingService {

    // 1. Khởi tạo bản ghi hóa đơn và tiền cọc khi tạo đơn đặt phòng mới
    void initializeBookingBilling(Booking booking);

    // 2. Thêm một khoản phụ phí vào đơn đặt phòng
    ChargeResponse addCharge(AddChargeRequest request);

    // 3. Ghi nhận thanh toán trước khi xác nhận đặt phòng.
    PaymentResponse processPayment(PaymentCreateRequest request);

    // Chỉ gọi trong giao dịch trả phòng, sau khi khóa đơn và đối chiếu minibar.
    void settleAtCheckout(Booking booking, CheckOutRequest.Settlement settlement, String note);

    // 4. Lấy bảng kê hóa đơn tổng hợp (để xem hoặc in hóa đơn)
    BillSummaryResponse getBillSummary(String bookingCode);

    // 5. Kiểm tra số tiền đã thu trước khi hoàn tất trả phòng.
    boolean isBookingPaidInFull(String bookingId);

    /**
     * Thực hiện thanh toán tiền cọc giữ chỗ cho đơn đặt phòng online.
     * - Ghi nhận giao dịch thanh toán loại DEPOSIT
     * - Tự động cập nhật Booking từ PENDING sang CONFIRMED
     * - Cập nhật số tiền depositAmount trong Booking
     */
    PaymentResponse payDeposit(DepositPaymentRequest request);

    // 5. Hoàn tiền cọc khi khách hủy phòng
    PaymentResponse processRefund(RefundRequest request);

    // 6. Tạo đường dẫn thanh toán qua cổng VNPAY (Online Booking)
    VnPayPaymentUrlResponse createVnPayPaymentUrl(VnPayPaymentUrlRequest request, HttpServletRequest httpRequest);

    // 7. Tiếp nhận Webhook IPN từ server VNPAY (Server-to-Server)
    VnPayIpnResponse processVnPayIpn(Map<String, String> vnpParams);

    // 8. Xử lý Return URL khi người dùng redirect về từ VNPAY (Client Redirect)
    VnPayCallbackResponse processVnPayReturn(Map<String, String> vnpParams);

    // xử lý xuất báo cáo ca
    ShiftReportResponse getShiftReport(Instant fromTime, Instant toTime, String staffUsername);
}
