package com.hotelhub.billing.domain;

import com.hotelhub.billing.constant.BillingConstants;
import com.hotelhub.billing.enums.PaymentMethod;
import com.hotelhub.billing.enums.PaymentStatus;
import com.hotelhub.billing.enums.PaymentType;
import com.hotelhub.common.domain.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Table(
        name = "payments",
        indexes = {
                @Index(name = "idx_payments_booking_id", columnList = "booking_id"),
                @Index(name = "idx_payments_payment_status", columnList = "payment_status")
        }
)
public class Payment extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private String paymentId;

    public String getId() {
        return this.paymentId;
    }

    public void setId(String id) {
        this.paymentId = id;
    }

    @Column(name = "booking_id", nullable = false)
    private String bookingId;

    @Column(name = "amount", precision = 14, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal amount = BigDecimal.ZERO;

    @Column(name = "payment_code", nullable = false, unique = true, length = 50)
    private String paymentCode;

    @Column(name = "payment_type", nullable = false, length = 30)
    @Enumerated(EnumType.STRING)
    private PaymentType paymentType;

    @Column(name = "payment_method", nullable = false, length = 30)
    @Enumerated(EnumType.STRING)
    private PaymentMethod paymentMethod;

    @Column(name = "payment_status", nullable = false, length = 30)
    @Enumerated(EnumType.STRING)
    private PaymentStatus paymentStatus;

    @Column(name = "note", length = 500)
    private String note;

    @PrePersist
    public void prePersist() {
        if (this.paymentCode == null || this.paymentCode.isBlank()) {
            this.paymentCode = BillingConstants.PREFIX_PAYMENT + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        }
    }
}
