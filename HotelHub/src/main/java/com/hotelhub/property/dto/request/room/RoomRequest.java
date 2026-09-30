package com.hotelhub.property.dto.request.room;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record RoomRequest(

        @NotBlank(message = "Số phòng không được để trống")
        @Size(max = 20, message = "Số phòng không vượt quá 20 ký tự")
        @Pattern(regexp = "^[A-Za-z0-9.-]+$", message = "Số phòng chỉ gồm chữ cái, chữ số, dấu chấm hoặc gạch ngang")
        String roomNumber,

        @NotNull(message = "Tầng không được để trống")
        @Min(value = -5, message = "Tầng hầm thấp nhất là -5")
        @Max(value = 150, message = "Tầng cao nhất là 150")
        Integer floor,

        @NotNull(message = "Loại phòng không được để trống")
        UUID roomTypeId,

        @Size(max = 500, message = "Ghi chú không dài quá 500 ký tự")
        String note,

        Boolean active
) {
    public RoomRequest {
        roomNumber = (roomNumber != null) ? roomNumber.trim() : null;
        note = (note != null) ? note.trim() : null;
        if (active == null) active = true;
    }
}