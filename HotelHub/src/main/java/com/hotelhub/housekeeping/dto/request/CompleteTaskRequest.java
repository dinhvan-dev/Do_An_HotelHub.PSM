package com.hotelhub.housekeeping.dto.request;

import jakarta.validation.constraints.Size;
import lombok.*;

import java.util.Map;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CompleteTaskRequest {

    // Ghi chú sau khi dọn (VD: "Đã thay ga, minibar khách đã dùng 1 lon bia, đồ đạc nguyên vẹn")
    @Size(max = 500, message = "Ghi chú hoàn thành không vượt quá 500 ký tự")
    private String notes;

    @Size(max = 20)
    private Map<String, Integer> minibarItems;

    private Boolean inspectionPassed;
}
