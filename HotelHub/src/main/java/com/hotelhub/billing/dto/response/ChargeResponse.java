package com.hotelhub.billing.dto.response;

import com.hotelhub.billing.enums.ChargeType;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ChargeResponse {

    private String bookingChargeId;
    private String id;
    private String bookingId;
    private ChargeType chargeType;
    private String description;
    private Integer quantity;
    private BigDecimal unitPrice;
    private BigDecimal amount;
    private String note;
    private Instant createdAt;
    private String createdBy;
}
