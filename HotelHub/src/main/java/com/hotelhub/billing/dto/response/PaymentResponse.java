package com.hotelhub.billing.dto.response;

import com.hotelhub.billing.enums.PaymentMethod;
import com.hotelhub.billing.enums.PaymentStatus;
import com.hotelhub.billing.enums.PaymentType;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class PaymentResponse {

    private String paymentId;
    private String id;
    private String bookingId;
    private String paymentCode;
    private BigDecimal amount;
    private PaymentType paymentType;
    private PaymentMethod paymentMethod;
    private PaymentStatus paymentStatus;
    private String note;
    private Instant createdAt;
    private String createdBy;
}
