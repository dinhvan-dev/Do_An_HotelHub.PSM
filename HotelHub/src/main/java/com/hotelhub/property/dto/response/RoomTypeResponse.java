package com.hotelhub.property.dto.response;

import com.hotelhub.property.domain.LodgingKind;
import com.hotelhub.property.domain.RoomViewType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;

public record RoomTypeResponse(
        String roomTypeId,
        String id,
        String name,
        String code,
        String description,
        String roomCategoryId,
        String roomCategoryCode,
        String roomCategoryName,
        Integer tierLevel,
        String bedConfiguration,
        RoomViewType viewType,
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
        Instant updatedAt,
        LodgingKind lodgingKind,
        Integer bedroomCount
) {
}
