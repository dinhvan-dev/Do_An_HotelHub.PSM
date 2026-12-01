package com.hotelhub.property.dto.response;

import com.hotelhub.property.domain.RoomViewType;

import java.util.List;

/**
 * Thông tin trưng bày công khai của từng phòng vật lý thuộc một Loại phòng
 * (chỉ lộ số phòng, tầng, hướng nhìn và bộ ảnh thực tế — không lộ trạng thái vận hành hay dữ liệu khách).
 */
public record PublicRoomShowcaseResponse(
        String roomId,
        String id,
        String roomNumber,
        Integer floor,
        RoomViewType viewType,
        String coverImageUrl,
        List<String> galleryImages,
        boolean hasCustomImages
) {
}
