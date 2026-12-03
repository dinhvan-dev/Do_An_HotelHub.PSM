package com.hotelhub.housekeeping.dto.response;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RoomCleaningSummaryResponse {

    // Thống kê trạng thái phòng vật lý
    private long totalRooms;              // Tổng số phòng trong toàn khách sạn
    private long vacantCleanRooms;       // Số phòng trống sạch (Sẵn sàng đón khách)
    private long vacantDirtyRooms;       // Số phòng trống bẩn (Đang chờ dọn dẹp)
    private long occupiedRooms;          // Số phòng đang có khách lưu trú
    private long cleaningRooms;
    private long maintenanceRooms;       // Số phòng đang hỏng hóc / bảo trì

    // Thống kê tiến độ nhiệm vụ dọn dẹp hôm nay
    private long pendingTasks;           // Số việc chưa ai dọn / chưa phân công
    private long inProgressTasks;        // Số việc nhân viên đang dọn dở dang
    private long completedTasksToday;    // Số phòng đã dọn xong hoàn tất hôm nay
}
