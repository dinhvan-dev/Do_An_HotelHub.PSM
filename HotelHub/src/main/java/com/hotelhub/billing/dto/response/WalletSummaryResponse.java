package com.hotelhub.billing.dto.response;

import lombok.*;

import java.math.BigDecimal;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WalletSummaryResponse {
    private String walletId;
    private String userId;
    private String guestId;
    private BigDecimal balance;
    private BigDecimal totalTopUp;
    private BigDecimal totalRefunded;
    private BigDecimal totalSpent;
    private List<WalletTransactionResponse> recentTransactions;
}
