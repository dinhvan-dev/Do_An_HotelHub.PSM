package com.hotelhub.housekeeping.dto.request;

import com.hotelhub.housekeeping.enums.TaskPriority;
import com.hotelhub.housekeeping.enums.TaskType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateTaskRequest {

    @NotBlank(message = "ID phòng không được để trống")
    private String roomId;

    @NotNull(message = "Loại công việc dọn phòng không được để trống")
    private TaskType taskType;

    @Builder.Default
    private TaskPriority taskPriority = TaskPriority.NORMAL;

    // Có thể để trống nếu chưa chỉ định nhân viên ngay lúc tạo
    private String assignedStaffId;

    @Size(max = 500, message = "Ghi chú không được vượt quá 500 ký tự")
    private String notes;
}