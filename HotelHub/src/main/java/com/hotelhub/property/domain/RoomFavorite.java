package com.hotelhub.property.domain;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "room_favorites")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class RoomFavorite {
    @EmbeddedId
    private RoomGuestKey id;
}
