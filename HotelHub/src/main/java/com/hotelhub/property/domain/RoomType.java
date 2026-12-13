package com.hotelhub.property.domain;

import com.hotelhub.common.domain.BaseEntity;
import jakarta.persistence.*;
import jakarta.validation.constraints.Min;
import lombok.*;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.ColumnDefault;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Entity
@Table(
        name = "room_types",
        indexes = {
                @Index(name = "idx_room_types_active", columnList = "is_active"),
                @Index(name = "idx_room_types_category_id", columnList = "room_category_id")
        }
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RoomType extends BaseEntity {
        public static int totalGuestCapacity(int maxOccupancy, Integer extraAdultsAllowed, Integer extraChildrenAllowed) {
                return maxOccupancy
                            + (extraAdultsAllowed != null ? extraAdultsAllowed : 0)
                            + (extraChildrenAllowed != null ? extraChildrenAllowed : 0);
        }

        @Id
        @GeneratedValue(strategy = GenerationType.UUID)
        @Column(name = "id")
        private String roomTypeId; // id của loại phòng

        public String getId() {
            return this.roomTypeId;
        }

        public void setId(String id) {
            this.roomTypeId = id;
        }

        @Column(name = "name", nullable = false, length = 100)
        private String name; // tên loại phòng

        @Column(name = "code", nullable = false, length = 50)
        private String code; // mã loại phòng VD: RT_STD, RT_DLX

        @Column(name = "description", columnDefinition = "TEXT")
        private String description; // mô tả loại phòng

        @ManyToOne(fetch = FetchType.LAZY)
        @JoinColumn(name = "room_category_id")
        private RoomCategory roomCategory; // Hạng phòng cha (Standard, Superior, Deluxe, Suite...)

    @Enumerated(EnumType.STRING)
    @Column(name = "lodging_kind", nullable = false, length = 20)
    @ColumnDefault("'ROOM'")
    @Builder.Default
    private LodgingKind lodgingKind = LodgingKind.ROOM;

    @Min(1)
    @Column(name = "bedroom_count", nullable = false)
    @ColumnDefault("1")
    @Builder.Default
    private Integer bedroomCount = 1;

        @Column(name = "bed_configuration", length = 50)
        private String bedConfiguration; // Cấu hình giường VD: 1 Giường King, 2 Giường đơn Twin

        @Enumerated(EnumType.STRING)
        @Column(name = "view_type", length = 30)
        private RoomViewType viewType; // Hướng nhìn mặc định của loại phòng (OCEAN, CITY, GARDEN...)

        @Column(name = "base_price", nullable = false, precision = 12, scale = 2)
        private BigDecimal basePrice; // giá cơ bản loại phòng

        @Column(name = "max_occupancy", nullable = false)
        private Integer maxOccupancy; // số người tối đa loại phòng

        @Builder.Default
        @Column(name = "extra_adults_allowed", nullable = false)
        private Integer extraAdultsAllowed = 0; // số người lớn thêm vào loại phòng

        @Builder.Default
        @Column(name = "extra_children_allowed", nullable = false)
        private Integer extraChildrenAllowed = 0; // số trẻ em thêm vào loại phòng

        @Column(name = "size_m2")
        private Double sizeM2; // diện tích loại phòng

        @Column(name = "cover_image_url", length = 500)
        private String coverImageUrl; // ảnh đại diện loại phòng

        @Builder.Default
        @Column(name = "is_active", nullable = false)
        private boolean active = true; // trạng thái hoạt động

        @Builder.Default
        @BatchSize(size = 50)
        @ElementCollection(fetch = FetchType.LAZY)
        @CollectionTable(name = "room_type_amenities", joinColumns = @JoinColumn(name = "room_type_id"))
        @Column(name = "amenity", nullable = false, length = 100)
        private Set<String> amenities = new HashSet<>(); // tiện ích loại phòng

        @Builder.Default
        @BatchSize(size = 50)
        @ElementCollection(fetch = FetchType.LAZY)
        @CollectionTable(name = "room_type_images", joinColumns = @JoinColumn(name = "room_type_id"))
        @OrderColumn(name = "display_order")
        @Column(name = "image_url", nullable = false, length = 500)
        private List<String> galleryImages = new ArrayList<>(); // ảnh loại phòng

        // Phí nhận phòng sớm theo mỗi giờ (VD: 50.000 VNĐ / giờ)
        @Builder.Default
        @Column(name = "early_checkin_hourly_fee", precision = 12, scale = 2)
        private BigDecimal earlyCheckinHourlyFee = BigDecimal.ZERO;

        // Phí trả phòng trễ theo mỗi giờ (VD: 80.000 VNĐ / giờ)
        @Builder.Default
        @Column(name = "late_checkout_hourly_fee", precision = 12, scale = 2)
        private BigDecimal lateCheckoutHourlyFee = BigDecimal.ZERO;
}
