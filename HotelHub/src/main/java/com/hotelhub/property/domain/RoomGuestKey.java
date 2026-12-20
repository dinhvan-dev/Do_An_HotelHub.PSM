package com.hotelhub.property.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;

@Embeddable
public record RoomGuestKey(
        @Column(name = "user_id") String userId,
        @Column(name = "room_type_id") String roomTypeId
) implements Serializable {}
