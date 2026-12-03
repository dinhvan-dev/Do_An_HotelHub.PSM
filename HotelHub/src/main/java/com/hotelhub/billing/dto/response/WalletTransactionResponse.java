package com.hotelhub.billing.dto.response;

import com.hotelhub.billing.enums.WalletTransactionStatus;
import com.hotelhub.billing.enums.WalletTransactionType;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WalletTransactionResponse {
    private String id;
    private String transactionCode;
    private WalletTransactionType type;
    private WalletTransactionStatus status;
    private BigDecimal amount;
    private BigDecimal balanceBefore;
    private BigDecimal balanceAfter;
    private String referenceCode;
    private String description;
    private Instant createdAt;
}
