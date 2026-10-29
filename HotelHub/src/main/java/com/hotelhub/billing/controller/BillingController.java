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
     * Thu tiền khách (Tiền cọc hoặc Tất toán trả phòng)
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

    @PostMapping("/deposits")
    @ResponseStatus(HttpStatus.CREATED)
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
}
