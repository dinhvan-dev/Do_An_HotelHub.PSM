package com.hotelhub.housekeeping.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AssignTaskRequest {

    @NotBlank(message = "ID nhân viên buồng phòng không được để trống")
    private String assignedStaffId;

    @Size(max = 500, message = "Ghi chú phân công không vượt quá 500 ký tự")
    private String notes;
}