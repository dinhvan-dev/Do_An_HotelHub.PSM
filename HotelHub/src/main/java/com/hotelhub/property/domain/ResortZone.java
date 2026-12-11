package com.hotelhub.property.domain;

import com.hotelhub.common.domain.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "resort_zones")
@Getter
@Setter
@NoArgsConstructor
public class ResortZone extends BaseEntity {

    public static final String MAIN_BUILDING_ID = "00000000-0000-4000-8000-000000000001";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(length = 36)
    private String id;

    @Column(nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Kind kind;

    public enum Kind {
        BUILDING,
        STANDALONE
    }
}
