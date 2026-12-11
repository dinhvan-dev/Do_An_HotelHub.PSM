package com.hotelhub.property.dto.request.room;

import com.hotelhub.property.domain.RoomViewType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

public record RoomRequest(

        @NotBlank(message = "Số phòng không được để trống")
        @Size(max = 20, message = "Số phòng không vượt quá 20 ký tự")
        @Pattern(regexp = "^[A-Za-z0-9.-]+$", message = "Số phòng chỉ gồm chữ cái, chữ số, dấu chấm hoặc gạch ngang")
        String roomNumber,

        @Min(value = -5, message = "Tầng hầm thấp nhất là -5")
        @Max(value = 150, message = "Tầng cao nhất là 150")
        Integer floor,

        @NotBlank(message = "Loại phòng không được để trống")
        String roomTypeId,

        RoomViewType viewType,

        @Size(max = 500, message = "Ghi chú không dài quá 500 ký tự")
        String note,

        Boolean active,

        @Size(max = 500, message = "Đường dẫn ảnh đại diện không vượt quá 500 ký tự")
        String coverImageUrl,

        List<@NotBlank(message = "Đường dẫn ảnh không được để trống") @Size(max = 500, message = "Đường dẫn ảnh không vượt quá 500 ký tự") String> galleryImages,

        @Size(max = 36)
        String zoneId
) {
    public RoomRequest(String roomNumber, Integer floor, String roomTypeId, String note, Boolean active) {
        this(roomNumber, floor, roomTypeId, null, note, active, null, null);
    }

    public RoomRequest(
            String roomNumber, Integer floor, String roomTypeId, String note, Boolean active,
            String coverImageUrl, List<String> galleryImages
    ) {
        this(roomNumber, floor, roomTypeId, null, note, active, coverImageUrl, galleryImages);
    }

    public RoomRequest(
            String roomNumber, Integer floor, String roomTypeId, RoomViewType viewType,
            String note, Boolean active, String coverImageUrl, List<String> galleryImages
    ) {
        this(roomNumber, floor, roomTypeId, viewType, note, active, coverImageUrl, galleryImages, null);
    }

    public RoomRequest {
        roomNumber = (roomNumber != null) ? roomNumber.trim() : null;
        note = (note != null) ? note.trim() : null;
        zoneId = zoneId == null || zoneId.isBlank() ? null : zoneId.strip();
        if (active == null) active = true;
        coverImageUrl = (coverImageUrl != null && !coverImageUrl.isBlank()) ? coverImageUrl.trim() : null;
        if (galleryImages != null) {
            LinkedHashSet<String> normalized = new LinkedHashSet<>();
            for (String img : galleryImages) {
                if (img != null && !img.isBlank()) {
                    normalized.add(img.trim());
                }
            }
            galleryImages = new ArrayList<>(normalized);
        }
    }
}
