package com.hotelhub.property.dto.request.roomtype;

import com.hotelhub.property.domain.LodgingKind;
import com.hotelhub.property.domain.RoomViewType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public record RoomTypeCreateRequest(

        @NotBlank(message = "Tên loại phòng không được để trống")
        @Size(max = 100, message = "Tên loại phòng không vượt quá 100 ký tự")
        String name,

        @NotBlank(message = "Mã loại phòng không được để trống")
        @Size(max = 50, message = "Mã loại phòng không vượt quá 50 ký tự")
        @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "Mã loại phòng chỉ gồm chữ cái, chữ số, gạch dưới (_) hoặc gạch ngang (-)")
        String code,

        String description,

        @NotBlank(message = "Hạng phòng không được để trống")
        String roomCategoryId,

        @Size(max = 50, message = "Thông tin cấu hình giường không vượt quá 50 ký tự")
        String bedConfiguration,

        RoomViewType viewType,

        @NotNull(message = "Giá cơ bản không được để trống")
        @DecimalMin(value = "0.0", inclusive = false, message = "Giá cơ bản phải lớn hơn 0")
        @Digits(integer = 12, fraction = 2, message = "Giá cơ bản tối đa 12 số nguyên và 2 số thập phân")
        BigDecimal basePrice,

        @NotNull(message = "Sức chứa tiêu chuẩn không được để trống")
        @Min(value = 1, message = "Sức chứa tiêu chuẩn tối thiểu là 1 người")
        @Max(value = 20, message = "Sức chứa tiêu chuẩn không vượt quá 20 người")
        Integer maxOccupancy,

        @Min(value = 0, message = "Số người lớn ở thêm không được âm")
        @Max(value = 5, message = "Số người lớn ở thêm tối đa là 5")
        Integer extraAdultsAllowed,

        @Min(value = 0, message = "Số trẻ em ở thêm không được âm")
        @Max(value = 5, message = "Số trẻ em ở thêm tối đa là 5")
        Integer extraChildrenAllowed,

        @Positive(message = "Diện tích phòng phải lớn hơn 0")
        @Max(value = 1000, message = "Diện tích phòng không vượt quá 1000 m2")
        Double sizeM2,

        @Size(max = 500, message = "Đường dẫn ảnh đại diện không vượt quá 500 ký tự")
        String coverImageUrl,

        Boolean active,

        Set<@NotBlank(message = "Tiện ích không được để trống") @Size(max = 100) String> amenities,

        List<@NotBlank(message = "Đường dẫn ảnh không được để trống") @Size(max = 500) String> galleryImages,

        LodgingKind lodgingKind,

        @Min(value = 1, message = "Số phòng ngủ tối thiểu là 1")
        Integer bedroomCount
) {
    public RoomTypeCreateRequest {
        name = (name != null) ? name.trim() : null;
        code = (code != null) ? code.trim().toUpperCase() : null;
        roomCategoryId = (roomCategoryId != null && !roomCategoryId.isBlank()) ? roomCategoryId.trim() : null;
        bedConfiguration = (bedConfiguration != null && !bedConfiguration.isBlank()) ? bedConfiguration.trim() : null;
        coverImageUrl = (coverImageUrl != null && !coverImageUrl.isBlank()) ? coverImageUrl.trim() : null;
        if (extraAdultsAllowed == null) extraAdultsAllowed = 0;
        if (extraChildrenAllowed == null) extraChildrenAllowed = 0;
        if (active == null) active = true;
        if (lodgingKind == null) lodgingKind = LodgingKind.ROOM;
        if (bedroomCount == null) bedroomCount = 1;

        LinkedHashSet<String> normalizedAmenities = new LinkedHashSet<>();
        if (amenities != null) {
            for (String item : amenities) {
                if (item != null && !item.isBlank()) {
                    normalizedAmenities.add(item.trim());
                }
            }
        }
        amenities = normalizedAmenities;

        LinkedHashSet<String> normalizedGallery = new LinkedHashSet<>();
        if (galleryImages != null) {
            for (String img : galleryImages) {
                if (img != null && !img.isBlank()) {
                    normalizedGallery.add(img.trim());
                }
            }
        }
        galleryImages = new ArrayList<>(normalizedGallery);
    }
}
