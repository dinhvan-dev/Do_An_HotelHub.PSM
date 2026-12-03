package com.hotelhub.billing.dto.response;

import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VnPayCallbackResponse {
    private boolean success;
    private String bookingCode;
    private String transactionNo;
    private BigDecimal amount;
    private String bankCode;
    private String message;
    private boolean walletTopUp;
}