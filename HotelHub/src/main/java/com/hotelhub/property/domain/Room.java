package com.hotelhub.property.domain;

import com.hotelhub.common.domain.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.BatchSize;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
        name = "rooms",
        indexes = {
                @Index(name = "idx_rooms_room_type_id", columnList = "room_type_id"),
                @Index(name = "idx_rooms_type_status", columnList = "room_type_id, status"),
                @Index(name = "idx_rooms_floor", columnList = "floor"),
                @Index(name = "idx_rooms_resort_zone", columnList = "resort_zone_id")
        }
)
public class Room extends BaseEntity {

        @Id
        @GeneratedValue(strategy = GenerationType.UUID)
        @Column(name = "id")
        private String roomId; // id của phòng

        public String getId() {
            return this.roomId;
        }

        public void setId(String id) {
            this.roomId = id;
        }

        @Column(name = "room_number", nullable = false, length = 20)
        private String roomNumber; // số phòng

        @Column(name = "floor")
        private Integer floor; // tầng

        @ManyToOne(fetch = FetchType.LAZY)
        @JoinColumn(name = "resort_zone_id", foreignKey = @ForeignKey(name = "fk_rooms_resort_zone"))
        private ResortZone resortZone;

        @ManyToOne(fetch = FetchType.LAZY, optional = false)
        @JoinColumn(name = "room_type_id", nullable = false)
        private RoomType roomType;

        @Enumerated(EnumType.STRING)
        @Column(name = "status", nullable = false, length = 30)
        @Builder.Default
        private RoomStatus status = RoomStatus.VACANT_CLEAN; // trạng thái phòng

        @Enumerated(EnumType.STRING)
        @Column(name = "view_type", length = 30)
        private RoomViewType viewType; // hướng nhìn riêng của phòng (trống -> tự kế thừa từ Loại phòng)

        @Column(name = "note", length = 500)
        private String note; // ghi chú phòng

        @Column(name = "cover_image_url", length = 500)
        private String coverImageUrl; // ảnh đại diện riêng của phòng (trống -> dùng ảnh loại phòng)

        @Builder.Default
        @BatchSize(size = 50)
        @ElementCollection(fetch = FetchType.LAZY)
        @CollectionTable(name = "room_images", joinColumns = @JoinColumn(name = "room_id"))
        @OrderColumn(name = "display_order")
        @Column(name = "image_url", nullable = false, length = 500)
        private List<String> galleryImages = new ArrayList<>(); // thư viện ảnh riêng của phòng

        @Column(name = "is_active", nullable = false)
        @Builder.Default
        private boolean active = true; // trạng thái hoạt động
}
