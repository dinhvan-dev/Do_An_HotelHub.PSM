package com.hotelhub.booking.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.util.List;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CheckInRequest {

    @NotEmpty(message = "Danh sách gán phòng vật lý không được để trống")
    private List<@Valid RoomAssignment> roomAssignments;

    @Size(max = 500, message = "Ghi chú nhận phòng không vượt quá 500 ký tự")
    private String note;

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RoomAssignment {

        @NotNull(message = "ID mục đặt phòng (bookingItemId) không được để trống")
        private UUID bookingItemId;

        @NotNull(message = "ID phòng vật lý (roomId) không được để trống")
        private UUID roomId;
    }
}