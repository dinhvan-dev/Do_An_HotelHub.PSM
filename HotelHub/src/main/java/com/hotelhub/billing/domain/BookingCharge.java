package com.hotelhub.billing.domain;

import com.hotelhub.billing.enums.ChargeType;
import com.hotelhub.common.domain.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Table(
        name = "booking_charges",
        indexes = {
                @Index(name = "idx_booking_charges_booking_id", columnList = "booking_id"),
                @Index(name = "idx_booking_charges_charge_type", columnList = "charge_type")
        }
)
public class BookingCharge extends BaseEntity {

        @Id
        @GeneratedValue(strategy = GenerationType.UUID)
        @Column(name = "id")
        private String bookingChargeId;

        public String getId() {
                return this.bookingChargeId;
        }

        public void setId(String id) {
                this.bookingChargeId = id;
        }

        public String getChargeId() {
                return this.bookingChargeId;
        }

        public void setChargeId(String chargeId) {
                this.bookingChargeId = chargeId;
        }

        @Column(name = "booking_id", nullable = false)
        private String bookingId; // ID của đơn đặt phòng

        @Enumerated(EnumType.STRING)
        @Column(name = "charge_type", nullable = false, length = 50)
        private ChargeType chargeType; // Loại phí

        @Column(name = "description", nullable = false, length = 255)
        private String description; // Mô tả

        @Builder.Default
        @Column(name = "quantity", nullable = false)
        private Integer quantity = 1; // Số lượng

        @Column(name = "unit_price", nullable = false, precision = 14, scale = 2)
        @Builder.Default
        private BigDecimal unitPrice = BigDecimal.ZERO; // Đơn giá

        @Column(name = "amount", nullable = false, precision = 14, scale = 2)
        @Builder.Default
        private BigDecimal amount = BigDecimal.ZERO; // Tổng tiền

        @Column(name = "note", length = 500)
        private String note; // Ghi chú

        @PrePersist
        public void prePersist() {
                calculateAmount();
        }

        @PreUpdate
        public void calculateAmount() {
                // Nếu có unitPrice > 0 thì tự tính amount = unitPrice * quantity
                if (this.unitPrice != null && this.unitPrice.compareTo(BigDecimal.ZERO) > 0 && this.quantity != null) {
                        this.amount = this.unitPrice.multiply(BigDecimal.valueOf(this.quantity));
                } else if (this.amount != null && (this.unitPrice == null || this.unitPrice.compareTo(BigDecimal.ZERO) == 0)) {
                        this.unitPrice = this.amount;
                        this.quantity = 1;
                }
        }
}
