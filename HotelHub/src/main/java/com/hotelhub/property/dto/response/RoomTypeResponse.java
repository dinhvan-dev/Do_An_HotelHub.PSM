package com.hotelhub.property.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public record RoomTypeResponse(
        UUID id,
        String name,
        String code,
        String description,
        String bedConfiguration,
        BigDecimal basePrice,
        Integer maxOccupancy,
        Integer extraAdultsAllowed,
        Integer extraChildrenAllowed,
        Double sizeM2,
        String coverImageUrl,
        boolean active,
        Set<String> amenities,
        List<String> galleryImages,
        Instant createdAt,
        Instant updatedAt
) {
}