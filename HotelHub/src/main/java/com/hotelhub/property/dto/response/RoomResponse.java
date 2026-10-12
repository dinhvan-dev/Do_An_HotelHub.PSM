package com.hotelhub.property.dto.response;

import com.hotelhub.property.domain.RoomStatus;

import java.math.BigDecimal;
import java.time.Instant;
public record RoomResponse(
        String roomId,
        String id,
        String roomNumber,
        Integer floor,
        RoomStatus status,
        String note,
        boolean active,

        // Thông tin phẳng của Loại phòng (RoomType Flat info)
        String roomTypeId,
        String roomTypeName,
        String roomTypeCode,
        BigDecimal basePrice,

        Instant createdAt,
        Instant updatedAt
) {
}