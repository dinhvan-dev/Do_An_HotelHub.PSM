package com.hotelhub.booking.domain;

import com.hotelhub.common.domain.BaseEntity;
import com.hotelhub.property.domain.RoomViewType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.BatchSize;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
        name = "bookings",
        indexes = {
                @Index(name = "idx_bookings_guest_id", columnList = "guest_id"),
                @Index(name = "idx_bookings_dates_status", columnList = "check_in_date, check_out_date, status"),
                @Index(name = "idx_bookings_status", columnList = "status")
        }
)
// Định nghĩa sẵn EntityGraph chuẩn JPA để tầng Repository gọi dùng ngay
@NamedEntityGraph(name = "Booking.withItems", attributeNodes = @NamedAttributeNode("items"))
public class Booking extends BaseEntity {

        @Id
        @GeneratedValue(strategy = GenerationType.UUID)
        @Column(name = "id")
        private String bookingId; // Khóa chính - định danh duy nhất của đơn đặt phòng

        public String getId() {
            return this.bookingId;
        }

        public void setId(String id) {
            this.bookingId = id;
        }

        @Column(name = "booking_code", nullable = false, unique = true, length = 30)
        private String bookingCode; // Mã đơn đặt phòng - định danh duy nhất của đơn đặt phòng

        @Column(name = "guest_id", nullable = false)
        private String guestId; // Khách hàng đặt phòng

        @Column(name = "check_in_date", nullable = false)
        private LocalDate checkInDate; // Ngày nhận phòng

        @Column(name = "check_out_date", nullable = false)
        private LocalDate checkOutDate; // Ngày trả phòng

        // Giữ nguyên lịch đặt và giá đã thỏa thuận khi khách nhận muộn hoặc trả sớm.
        @Column(name = "actual_check_in_date")
        private LocalDate actualCheckInDate;

        @Column(name = "actual_check_out_date")
        private LocalDate actualCheckOutDate;

        @Column(name = "expected_check_in_time")
        private LocalTime expectedCheckInTime;

        @Column(name = "expected_check_out_time")
        private LocalTime expectedCheckOutTime;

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

        @Enumerated(EnumType.STRING)
        @Column(name = "floor_preference", nullable = false, length = 20)
        @Builder.Default
        private FloorPreference floorPreference = FloorPreference.ANY; // Sở thích tầng (ANY / HIGH / LOW)

        @Enumerated(EnumType.STRING)
        @Column(name = "view_preference", length = 30)
        private RoomViewType viewPreference; // Sở thích hướng nhìn (null = bất kỳ)

        @Column(name = "prefer_adjacent_rooms", nullable = false)
        @Builder.Default
        private boolean preferAdjacentRooms = false; // Ưu tiên xếp các phòng gần nhau cùng tầng

        @Column(name = "prefer_quiet_room", nullable = false)
        @Builder.Default
        private boolean preferQuietRoom = false; // Ưu tiên phòng yên tĩnh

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
