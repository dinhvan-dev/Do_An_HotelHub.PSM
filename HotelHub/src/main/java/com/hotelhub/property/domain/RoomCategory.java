package com.hotelhub.property.domain;

import com.hotelhub.common.domain.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(
        name = "room_categories",
        indexes = {
                @Index(name = "idx_room_categories_active", columnList = "is_active"),
                @Index(name = "idx_room_categories_tier", columnList = "tier_level")
        }
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RoomCategory extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private String categoryId;

    public String getId() {
        return this.categoryId;
    }

    public void setId(String id) {
        this.categoryId = id;
    }

    @Column(name = "code", nullable = false, unique = true, length = 50)
    private String code; // VD: STD, SUP, DLX, SUT

    @Column(name = "name", nullable = false, length = 100)
    private String name; // VD: Standard, Superior, Deluxe, Suite

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Builder.Default
    @Column(name = "tier_level", nullable = false)
    private Integer tierLevel = 1; // Thứ hạng phòng (1 = Standard, 2 = Superior, 3 = Deluxe, 4 = Suite...)

    @Column(name = "cover_image_url", length = 500)
    private String coverImageUrl;

    @Builder.Default
    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
