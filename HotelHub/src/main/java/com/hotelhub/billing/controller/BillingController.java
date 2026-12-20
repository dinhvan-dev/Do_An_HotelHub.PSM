package com.hotelhub.billing.controller;

import com.hotelhub.billing.dto.request.*;
import com.hotelhub.billing.dto.response.*;
import com.hotelhub.billing.service.BillingService;
import com.hotelhub.common.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/billing")
@RequiredArgsConstructor
public class BillingController {

    private final BillingService billingService;

    /**
     * Thêm một khoản phụ phí (Minibar, giặt là, thêm người, hỏng đồ...) vào đơn đặt phòng
     */
    @PostMapping("/charges")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<ChargeResponse> addCharge(@Valid @RequestBody AddChargeRequest request) {
        return ApiResponse.created("Thêm phụ phí thành công", billingService.addCharge(request));
    }

    /**
     * Ghi nhận thanh toán trước. Tất toán thuộc thủ tục trả phòng.
     */
    @PostMapping("/payments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST', 'ACCOUNTANT')")
    public ApiResponse<PaymentResponse> processPayment(@Valid @RequestBody PaymentCreateRequest request) {
        return ApiResponse.created("Ghi nhận thanh toán thành công", billingService.processPayment(request));
    }

    /**
     * Lấy bảng kê hóa đơn chi tiết theo mã đặt phòng
     */
    @GetMapping("/bills/{bookingCode}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST', 'ACCOUNTANT')")
    public ApiResponse<BillSummaryResponse> getBillSummary(@PathVariable String bookingCode) {
        return ApiResponse.success(billingService.getBillSummary(bookingCode));
    }

    /**
     * Thu tiền cọc trực tiếp tại quầy lễ tân (Tiền mặt, Chuyển khoản, Thẻ POS)
     */
    @PostMapping("/deposits")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')") // <-- THÊM CHỐT CHẶN PHÂN QUYỀN
    public ApiResponse<PaymentResponse> payDeposit(@Valid @RequestBody DepositPaymentRequest request) {
        return ApiResponse.created("Thanh toán tiền cọc thành công", billingService.payDeposit(request));
    }

    /**
     * Hoàn tiền cọc khi khách hủy phòng hợp lệ
     */
    @PostMapping("/refunds")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ApiResponse<PaymentResponse> processRefund(@Valid @RequestBody RefundRequest request) {
        return ApiResponse.created("Xử lý hoàn tiền cọc thành công", billingService.processRefund(request));
    }

    /**
     * Tạo liên kết thanh toán VNPAY (cho phép chọn Cọc hoặc Trả đủ)
     */
    @PostMapping("/vnpay/create-payment-url")
    public ApiResponse<VnPayPaymentUrlResponse> createVnPayPaymentUrl(
            @Valid @RequestBody VnPayPaymentUrlRequest request,
            HttpServletRequest httpRequest
    ) {
        return ApiResponse.success("Tạo liên kết thanh toán thành công",
                billingService.createVnPayPaymentUrl(request, httpRequest));
    }

    /**
     * Webhook IPN: VNPAY gọi ngầm Server-to-Server để cập nhật trạng thái đơn
     */
    @GetMapping("/vnpay-ipn")
    public VnPayIpnResponse handleVnPayIpn(@RequestParam Map<String, String> vnpParams) {
        return billingService.processVnPayIpn(vnpParams);
    }

    /**
     * Return URL: Điều hướng trình duyệt của khách hàng quay về sau khi thanh toán
     */
    @GetMapping("/vnpay-return")
    public ApiResponse<VnPayCallbackResponse> handleVnPayReturn(@RequestParam Map<String, String> vnpParams) {
        return ApiResponse.success(billingService.processVnPayReturn(vnpParams));
    }

    /**
     * Báo cáo đối soát ca thu ngân (Dành cho Lễ tân giao ca và Kế toán đối soát)
     */
    @GetMapping("/shift-report")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST', 'ACCOUNTANT')")
    public ApiResponse<ShiftReportResponse> getShiftReport(
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE_TIME) java.time.Instant fromTime,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE_TIME) java.time.Instant toTime,
            @RequestParam(required = false) String staffUsername
    ) {
        return ApiResponse.success("Lấy báo cáo ca thu ngân thành công",
                billingService.getShiftReport(fromTime, toTime, staffUsername));
    }
}
