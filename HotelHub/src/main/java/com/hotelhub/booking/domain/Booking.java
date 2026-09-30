package com.hotelhub.booking.domain;

import com.hotelhub.common.domain.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.BatchSize;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString(onlyExplicitlyIncluded = true)
@Entity
@Table(name = "bookings", indexes = {
                @Index(name = "idx_bookings_code", columnList = "booking_code", unique = true),
                @Index(name = "idx_bookings_guest", columnList = "guest_id"),
                // Composite Index tối ưu tuyệt đối cho câu truy vấn kiểm tra trùng lịch đặt
                // phòng
                @Index(name = "idx_bookings_dates_status", columnList = "check_in_date, check_out_date, status")
})
// Định nghĩa sẵn EntityGraph chuẩn JPA để tầng Repository gọi dùng ngay
@NamedEntityGraph(name = "Booking.withItems", attributeNodes = @NamedAttributeNode("items"))
public class Booking extends BaseEntity {

        @Id
        @GeneratedValue(strategy = GenerationType.UUID)
        @Column(name = "id", updatable = false, nullable = false)
        @Setter(AccessLevel.NONE)
        @ToString.Include
        private UUID id; // Khóa chính - định danh duy nhất của đơn đặt phòng

        @ToString.Include
        @Column(name = "booking_code", nullable = false, unique = true, length = 30)
        private String bookingCode; // Mã đơn đặt phòng - định danh duy nhất của đơn đặt phòng

        @ToString.Include
        @Column(name = "guest_id", nullable = false)
        private UUID guestId; // Khách hàng đặt phòng

        @ToString.Include
        @Column(name = "check_in_date", nullable = false)
        private LocalDate checkInDate; // Ngày nhận phòng

        @ToString.Include
        @Column(name = "check_out_date", nullable = false)
        private LocalDate checkOutDate; // Ngày trả phòng

        @ToString.Include
        @Enumerated(EnumType.STRING)
        @Column(name = "status", nullable = false, length = 20)
        @Builder.Default
        private BookingStatus status = BookingStatus.PENDING; // Trạng thái đơn đặt phòng

        @Enumerated(EnumType.STRING)
        @Column(name = "source_type", nullable = false, length = 20)
        @Builder.Default
        private SourceType sourceType = SourceType.DIRECT; // Kênh đặt phòng

        @Column(name = "total_amount", nullable = false, precision = 14, scale = 2)
        @Builder.Default
        private BigDecimal totalAmount = BigDecimal.ZERO; // Tổng tiền đơn đặt phòng

        @Column(name = "deposit_amount", nullable = false, precision = 14, scale = 2)
        @Builder.Default
        private BigDecimal depositAmount = BigDecimal.ZERO; // Số tiền đặt cọc

        @Column(name = "special_requests", columnDefinition = "TEXT")
        private String specialRequests; // Yêu cầu đặc biệt

        @Column(name = "cancel_reason", columnDefinition = "TEXT")
        private String cancelReason; // Lý do hủy đơn đặt phòng

        @Column(name = "cancelled_at")
        private Instant cancelledAt; // Thời gian hủy đơn đặt phòng

        /**
         * @BatchSize: "Vũ khí" triệt tiêu N+1 Query tận gốc rễ.
         *             Tự động gom nhóm truy vấn tải trước 50 phần tử con trong 1 lần
         *             gọi DB.
         */
        @BatchSize(size = 50)
        @Builder.Default
        @OneToMany(mappedBy = "booking", cascade = CascadeType.ALL, orphanRemoval = true)
        private List<BookingItem> items = new ArrayList<>(); // Danh sách các phòng được đặt

        public void addItem(BookingItem item) {
                items.add(item);
                item.setBooking(this);
        }
}