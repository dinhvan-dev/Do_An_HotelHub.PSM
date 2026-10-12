package com.hotelhub.property.domain;

import com.hotelhub.common.domain.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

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
                @Index(name = "idx_rooms_floor", columnList = "floor")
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

        @Column(name = "room_number", nullable = false, unique = true, length = 20)
        private String roomNumber; // số phòng

        @Column(name = "floor", nullable = false)
        private Integer floor; // tầng

        @ManyToOne(fetch = FetchType.LAZY, optional = false)
        @JoinColumn(name = "room_type_id", nullable = false)
        private RoomType roomType;

        @Enumerated(EnumType.STRING)
        @Column(name = "status", nullable = false, length = 30)
        @Builder.Default
        private RoomStatus status = RoomStatus.VACANT_CLEAN; // trạng thái phòng

        @Column(name = "note", length = 500)
        private String note; // ghi chú phòng

        @Column(name = "is_active", nullable = false)
        @Builder.Default
        private boolean active = true; // trạng thái hoạt động
}