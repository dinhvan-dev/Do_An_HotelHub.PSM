package com.hotelhub.property.dto.response;

import com.hotelhub.property.domain.LodgingKind;
import com.hotelhub.property.domain.RoomStatus;
import com.hotelhub.property.domain.RoomViewType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record RoomResponse(
        String roomId,
        String id,
        String roomNumber,
        Integer floor,
        RoomStatus status,
        String note,
        boolean active,

        // Hướng nhìn riêng của phòng vật lý & hướng nhìn hiệu lực (tự kế thừa từ Loại phòng)
        RoomViewType viewType,
        RoomViewType roomTypeViewType,
        RoomViewType effectiveViewType,

        // Ảnh riêng của phòng vật lý & ảnh hiệu lực (tự kế thừa từ Loại phòng nếu phòng chưa đặt ảnh riêng)
        String coverImageUrl,
        List<String> galleryImages,
        String roomTypeCoverImageUrl,
        String effectiveCoverImageUrl,
        List<String> effectiveGalleryImages,

        // Thông tin phẳng của Loại phòng & Hạng phòng (Flat info)
        String roomTypeId,
        String roomTypeName,
        String roomTypeCode,
        String roomCategoryId,
        String roomCategoryName,
        BigDecimal basePrice,

        Instant createdAt,
        Instant updatedAt,
        String zoneId,
        String zoneName,
        LodgingKind lodgingKind,
        Integer bedroomCount
) {
}
