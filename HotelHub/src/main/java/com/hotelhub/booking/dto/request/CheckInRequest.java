package com.hotelhub.booking.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.util.List;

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

        @NotBlank(message = "ID mục đặt phòng (bookingItemId) không được để trống")
        private String bookingItemId;

        @NotBlank(message = "ID phòng vật lý (roomId) không được để trống")
        private String roomId;
    }
}