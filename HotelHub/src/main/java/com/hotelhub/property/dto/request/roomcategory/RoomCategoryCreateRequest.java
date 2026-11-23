package com.hotelhub.property.dto.request.roomcategory;

import jakarta.validation.constraints.*;

public record RoomCategoryCreateRequest(

        @NotBlank(message = "Mã hạng phòng không được để trống")
        @Size(max = 50, message = "Mã hạng phòng không vượt quá 50 ký tự")
        @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "Mã hạng phòng chỉ gồm chữ cái, chữ số, gạch dưới (_) hoặc gạch ngang (-)")
        String code,

        @NotBlank(message = "Tên hạng phòng không được để trống")
        @Size(max = 100, message = "Tên hạng phòng không vượt quá 100 ký tự")
        String name,

        String description,

        @Min(value = 1, message = "Cấp bậc hạng phòng tối thiểu là 1")
        @Max(value = 100, message = "Cấp bậc hạng phòng tối đa là 100")
        Integer tierLevel,

        @Size(max = 500, message = "Đường dẫn ảnh đại diện không vượt quá 500 ký tự")
        String coverImageUrl,

        Boolean active
) {
    public RoomCategoryCreateRequest {
        code = (code != null) ? code.trim().toUpperCase() : null;
        name = (name != null) ? name.trim() : null;
        description = (description != null) ? description.trim() : null;
        coverImageUrl = (coverImageUrl != null && !coverImageUrl.isBlank()) ? coverImageUrl.trim() : null;
        if (tierLevel == null) tierLevel = 1;
        if (active == null) active = true;
    }
}
