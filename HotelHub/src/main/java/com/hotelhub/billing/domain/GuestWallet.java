package com.hotelhub.billing.domain;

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
        name = "guest_wallets",
        indexes = {
                @Index(name = "idx_wallet_guest_id", columnList = "guest_id", unique = true),
                @Index(name = "idx_wallet_user_id", columnList = "user_id", unique = true)
        }
)
public class GuestWallet extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private String walletId;

    public String getId() {
        return this.walletId;
    }

    public void setId(String id) {
        this.walletId = id;
    }

    @Column(name = "user_id", unique = true)
    private String userId;

    @Column(name = "guest_id", unique = true)
    private String guestId;

    @Column(name = "balance", nullable = false, precision = 14, scale = 2)
    @Builder.Default
    private BigDecimal balance = BigDecimal.ZERO;
}
