package com.hotelhub.property.domain;

import com.hotelhub.common.domain.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString(onlyExplicitlyIncluded = true)
@Entity
@Table(name = "rooms", indexes = {
                @Index(name = "idx_rooms_number", columnList = "room_number", unique = true),
                @Index(name = "idx_rooms_floor", columnList = "floor"),
                @Index(name = "idx_rooms_type_status", columnList = "room_type_id, status")
})
public class Room extends BaseEntity {

        @Id
        @GeneratedValue(strategy = GenerationType.UUID)
        @Column(name = "id", updatable = false, nullable = false)
        @Setter(AccessLevel.NONE)
        @ToString.Include
        private UUID id; // id của phòng

        @ToString.Include
        @Column(name = "room_number", nullable = false, unique = true, length = 20)
        private String roomNumber; // số phòng

        @ToString.Include
        @Column(name = "floor", nullable = false)
        private Integer floor; // tầng

        @ManyToOne(fetch = FetchType.LAZY, optional = false)
        @JoinColumn(name = "room_type_id", nullable = false)
        private RoomType roomType; // Không gắn @ToString.Include để tránh Lazy loading khi log

        @ToString.Include
        @Enumerated(EnumType.STRING)
        @Column(name = "status", nullable = false, length = 30)
        @Builder.Default
        private RoomStatus status = RoomStatus.VACANT_CLEAN; // trạng thái phòng

        @ToString.Include
        @Column(name = "note", length = 500)
        private String note; // ghi chú phòng

        @ToString.Include
        @Column(name = "is_active", nullable = false)
        @Builder.Default
        private boolean active = true; // trạng thái hoạt động
}