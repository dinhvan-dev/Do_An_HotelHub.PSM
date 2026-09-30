package com.hotelhub.booking.domain;

import com.hotelhub.common.domain.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString(onlyExplicitlyIncluded = true)
@Entity
@Table(name = "booking_items", indexes = {
                // Composite Index tối ưu cho câu lệnh JOIN đếm phòng trống theo hạng phòng
                @Index(name = "idx_bi_room_type_booking", columnList = "room_type_id, booking_id"),
                // Composite Index tối ưu cho câu lệnh JOIN kiểm tra trùng phòng vật lý khi
                // Check-in
                @Index(name = "idx_bi_room_booking", columnList = "room_id, booking_id")
})
public class BookingItem extends BaseEntity {

        @Id
        @GeneratedValue(strategy = GenerationType.UUID)
        @Column(name = "id", updatable = false, nullable = false)
        @Setter(AccessLevel.NONE)
        @ToString.Include
        private UUID id; // Khóa chính - định danh duy nhất của từng dòng chi tiết phòng trong đơn đặt
                         // phòng

        @ManyToOne(fetch = FetchType.LAZY, optional = false)
        @JoinColumn(name = "booking_id", nullable = false)
        private Booking booking; // Đơn đặt phòng cha mà dòng này thuộc về

        @ToString.Include
        @Column(name = "room_type_id", nullable = false)
        private UUID roomTypeId; // Hạng phòng được đặt

        @ToString.Include
        @Column(name = "room_id")
        private UUID roomId; // Phòng vật lý được chỉ định (có thể null nếu chưa Check-in)

        @Column(name = "nightly_rate", nullable = false, precision = 14, scale = 2)
        @Builder.Default
        private BigDecimal nightlyRate = BigDecimal.ZERO; // Giá mỗi đêm

        @Column(name = "subtotal", nullable = false, precision = 14, scale = 2)
        @Builder.Default
        private BigDecimal subtotal = BigDecimal.ZERO; // Tổng tiền của dòng này

        @Column(name = "adults", nullable = false)
        @Builder.Default
        private Integer adults = 1; // Số người lớn

        @Column(name = "children", nullable = false)
        @Builder.Default
        private Integer children = 0; // Số trẻ em
}