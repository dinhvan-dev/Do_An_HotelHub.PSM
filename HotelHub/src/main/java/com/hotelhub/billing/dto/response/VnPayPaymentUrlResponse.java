package com.hotelhub.billing.dto.response;

import com.hotelhub.billing.enums.PaymentType;
import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VnPayPaymentUrlResponse {
    private String paymentUrl;
    private String bookingCode;
    private BigDecimal amount;
    private PaymentType paymentType;
}