package com.hotelhub.housekeeping.dto.response;

import com.hotelhub.property.domain.LodgingKind;

import com.hotelhub.housekeeping.enums.TaskPriority;
import com.hotelhub.housekeeping.enums.TaskStatus;
import com.hotelhub.housekeeping.enums.TaskType;
import lombok.*;

import java.time.Instant;
import java.util.Map;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HousekeepingTaskResponse {

    // ID định danh của nhiệm vụ (Cung cấp cả 2 để tương thích ngược)
    private String taskId;
    private String id;

    // Thông tin phòng cần dọn
    private String roomId;
    private String roomNumber;       // VD: "302", "501" (Rất quan trọng cho hiển thị)
    private Integer floor;           // VD: 3 (Tiện lọc dọn phòng theo tầng)
    private String zoneId;
    private String zoneName;
    private LodgingKind lodgingKind;
    private String roomTypeName;     // VD: "Deluxe King", "Standard Twin"

    // Thông tin nhân viên được phân công
    private String assignedStaffId;
    private String assignedStaffName; // VD: "Nguyễn Thị Hoa"

    // Chi tiết công việc
    private TaskType taskType;
    private TaskStatus taskStatus;
    private TaskPriority taskPriority;

    // Thời gian thực hiện
    private Instant startTime;
    private Instant completedTime;

    // Ghi chú công việc
    private String notes;
    private String completionNotes;
    private String bookingId;
    private Map<String, Integer> minibarItems;
    private Instant minibarPostedAt;
    private Boolean inspectionPassed;

    // Thời điểm tạo và cập nhật
    private Instant createdAt;
    private Instant updatedAt;
}
