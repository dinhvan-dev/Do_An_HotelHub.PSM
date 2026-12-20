package com.hotelhub.property.domain;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "room_reviews", indexes = @Index(name = "idx_room_reviews_recent", columnList = "room_type_id, reviewed_at"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class RoomReview {
    @EmbeddedId
    private RoomGuestKey id;

    @Column(nullable = false)
    private int rating;

    @Column(nullable = false, length = 1000)
    private String feedback;

    @Column(name = "reviewed_at", nullable = false)
    private Instant reviewedAt;
}
