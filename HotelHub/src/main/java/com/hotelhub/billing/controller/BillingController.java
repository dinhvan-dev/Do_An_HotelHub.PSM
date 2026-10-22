package com.hotelhub.billing.controller;

import com.hotelhub.billing.dto.request.AddChargeRequest;
import com.hotelhub.billing.dto.request.DepositPaymentRequest;
import com.hotelhub.billing.dto.request.PaymentCreateRequest;
import com.hotelhub.billing.dto.response.BillSummaryResponse;
import com.hotelhub.billing.dto.response.ChargeResponse;
import com.hotelhub.billing.dto.response.PaymentResponse;
import com.hotelhub.billing.service.BillingService;
import com.hotelhub.common.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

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
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<PaymentResponse> processPayment(@Valid @RequestBody PaymentCreateRequest request) {
        return ApiResponse.created("Ghi nhận thanh toán thành công", billingService.processPayment(request));
    }

    /**
     * Lấy bảng kê hóa đơn chi tiết theo mã đặt phòng
     */
    @GetMapping("/bills/{bookingCode}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<BillSummaryResponse> getBillSummary(@PathVariable String bookingCode) {
        return ApiResponse.success(billingService.getBillSummary(bookingCode));
    }

    @PostMapping("/deposits")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<PaymentResponse> payDeposit(@Valid @RequestBody DepositPaymentRequest request) {
        return ApiResponse.created("Thanh toán tiền cọc thành công", billingService.payDeposit(request));
    }
}
