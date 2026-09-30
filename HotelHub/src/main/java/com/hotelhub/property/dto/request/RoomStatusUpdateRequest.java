package com.hotelhub.property.dto.request;

import com.hotelhub.property.domain.RoomStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RoomStatusUpdateRequest(

        @NotNull(message = "Trạng thái phòng không được để trống")
        RoomStatus status,

        @Size(max = 500, message = "Ghi chú không dài quá 500 ký tự")
        String note
) {
    public RoomStatusUpdateRequest {
        note = (note != null) ? note.trim() : null;
    }
}