package com.hotelhub.billing.controller;

import com.hotelhub.billing.dto.request.WalletTopUpRequest;
import com.hotelhub.billing.dto.response.VnPayPaymentUrlResponse;
import com.hotelhub.billing.dto.response.WalletSummaryResponse;
import com.hotelhub.billing.dto.response.WalletTransactionResponse;
import com.hotelhub.billing.service.WalletService;
import com.hotelhub.common.response.ApiResponse;
import com.hotelhub.common.response.PageResponse;
import com.hotelhub.security.domain.CustomUserDetails;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/wallet")
@RequiredArgsConstructor
public class WalletController {

    private final WalletService walletService;

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<WalletSummaryResponse> getMyWallet(
            @AuthenticationPrincipal CustomUserDetails currentUser
    ) {
        return ApiResponse.success(walletService.getMyWallet(currentUser.getId()));
    }

    @GetMapping("/me/transactions")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<PageResponse<WalletTransactionResponse>> getMyWalletTransactions(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ApiResponse.success(walletService.getMyWalletTransactions(currentUser.getId(), pageable));
    }

    @PostMapping("/me/top-up/vnpay")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<VnPayPaymentUrlResponse> createTopUpVnPayUrl(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @Valid @RequestBody WalletTopUpRequest request,
            HttpServletRequest httpRequest
    ) {
        return ApiResponse.success(
                "Tạo liên kết nạp tiền Ví HotelHub qua VNPAY thành công",
                walletService.createTopUpVnPayUrl(currentUser.getId(), request, httpRequest)
        );
    }
}
