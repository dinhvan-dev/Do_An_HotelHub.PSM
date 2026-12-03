package com.hotelhub.billing.domain;

import com.hotelhub.billing.enums.WalletTransactionStatus;
import com.hotelhub.billing.enums.WalletTransactionType;
import com.hotelhub.common.domain.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
        name = "wallet_transactions",
        indexes = {
                @Index(name = "idx_wtx_wallet_created", columnList = "wallet_id, created_at"),
                @Index(name = "idx_wtx_code", columnList = "transaction_code", unique = true),
                @Index(name = "idx_wtx_ref_type", columnList = "reference_code, type")
        }
)
public class WalletTransaction extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private String transactionId;

    public String getId() {
        return this.transactionId;
    }

    public void setId(String id) {
        this.transactionId = id;
    }

    @Column(name = "wallet_id", nullable = false)
    private String walletId;

    @Column(name = "user_id")
    private String userId;

    @Column(name = "guest_id")
    private String guestId;

    @Column(name = "transaction_code", nullable = false, unique = true, length = 64)
    private String transactionCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 30)
    private WalletTransactionType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private WalletTransactionStatus status = WalletTransactionStatus.COMPLETED;

    @Column(name = "amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "balance_before", nullable = false, precision = 14, scale = 2)
    @Builder.Default
    private BigDecimal balanceBefore = BigDecimal.ZERO;

    @Column(name = "balance_after", nullable = false, precision = 14, scale = 2)
    @Builder.Default
    private BigDecimal balanceAfter = BigDecimal.ZERO;

    @Column(name = "reference_code", length = 100)
    private String referenceCode;

    @Column(name = "description", length = 500)
    private String description;
}
