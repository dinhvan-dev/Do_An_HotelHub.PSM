package com.hotelhub.billing.service;

import com.hotelhub.billing.dto.request.AddChargeRequest;
import com.hotelhub.billing.dto.request.DepositPaymentRequest;
import com.hotelhub.billing.dto.request.PaymentCreateRequest;
import com.hotelhub.billing.dto.request.RefundRequest;
import com.hotelhub.billing.dto.response.BillSummaryResponse;
import com.hotelhub.billing.dto.response.ChargeResponse;
import com.hotelhub.billing.dto.response.PaymentResponse;

import com.hotelhub.booking.domain.Booking;

import java.math.BigDecimal;

public interface BillingService {

    // 1. Khởi tạo bản ghi hóa đơn và tiền cọc khi tạo đơn đặt phòng mới
    void initializeBookingBilling(Booking booking);

    // 2. Thêm một khoản phụ phí vào đơn đặt phòng
    ChargeResponse addCharge(AddChargeRequest request);

    // 3. Thực hiện thu tiền (cọc hoặc tất toán)
    PaymentResponse processPayment(PaymentCreateRequest request);

    // 4. Lấy bảng kê hóa đơn tổng hợp (để xem hoặc in hóa đơn)
    BillSummaryResponse getBillSummary(String bookingCode);

    // 5. Kiểm tra hóa đơn của đơn đặt phòng đã tất toán hết nợ chưa (balance <= 0)
    boolean isBookingSettled(String bookingId);

    /**
     * Thực hiện thanh toán tiền cọc giữ chỗ cho đơn đặt phòng online.
     * - Ghi nhận giao dịch thanh toán loại DEPOSIT
     * - Tự động cập nhật Booking từ PENDING sang CONFIRMED
     * - Cập nhật số tiền depositAmount trong Booking
     */
    PaymentResponse payDeposit(DepositPaymentRequest request);

    // 5. Hoàn tiền cọc khi khách hủy phòng
    PaymentResponse processRefund(RefundRequest request);
}