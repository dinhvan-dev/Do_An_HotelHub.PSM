package com.hotelhub.property.dto.response;

import java.time.Instant;

public record RoomCategoryResponse(
        String categoryId,
        String id,
        String code,
        String name,
        String description,
        Integer tierLevel,
        String coverImageUrl,
        boolean active,
        long roomTypeCount,
        Instant createdAt,
        Instant updatedAt
) {
}
