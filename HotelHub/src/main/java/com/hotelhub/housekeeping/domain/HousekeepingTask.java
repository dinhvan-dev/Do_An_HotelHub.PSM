package com.hotelhub.housekeeping.domain;

import com.hotelhub.common.domain.BaseEntity;
import com.hotelhub.housekeeping.enums.TaskPriority;
import com.hotelhub.housekeeping.enums.TaskStatus;
import com.hotelhub.housekeeping.enums.TaskType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;

@Entity
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Table(
        name = "housekeeping_tasks",
        indexes = {
                @Index(name = "idx_hk_room_id", columnList = "room_id"),
                @Index(name = "idx_hk_staff_id", columnList = "assigned_staff_id"),
                @Index(name = "idx_hk_status", columnList = "task_status")
        }
)
public class HousekeepingTask extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private String taskId;

    public String getId() {
        return this.taskId;
    }

    public void setId(String id) {
        this.taskId = id;
    }

    // ID phòng vật lý cần dọn dẹp (Bắt buộc phải có)
    @Column(name = "room_id", nullable = false)
    private String roomId;

    // ID nhân viên được phân công (Có thể null khi mới tạo ở trạng thái PENDING)
    @Column(name = "assigned_staff_id")
    private String assignedStaffId;

    @Column(name = "booking_id")
    private String bookingId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "minibar_items")
    private Map<String, Integer> minibarItems;

    @Column(name = "minibar_posted_at")
    private Instant minibarPostedAt;

    @Column(name = "inspection_passed")
    private Boolean inspectionPassed;

    // Loại dọn dẹp: Dọn trả phòng, dọn phòng đang ở, tổng vệ sinh...
    @Enumerated(EnumType.STRING)
    @Column(name = "task_type", nullable = false, length = 30)
    private TaskType taskType;

    // Trạng thái công việc: PENDING, IN_PROGRESS, COMPLETED, CANCELLED
    @Enumerated(EnumType.STRING)
    @Column(name = "task_status", nullable = false, length = 30)
    @Builder.Default
    private TaskStatus taskStatus = TaskStatus.PENDING;

    // Mức độ ưu tiên: LOW, NORMAL, HIGH, URGENT
    @Enumerated(EnumType.STRING)
    @Column(name = "task_priority", nullable = false, length = 30)
    @Builder.Default
    private TaskPriority taskPriority = TaskPriority.NORMAL;

    // Thời điểm bắt đầu dọn phòng
    @Column(name = "start_time")
    private Instant startTime;

    // Thời điểm dọn dẹp xong
    @Column(name = "completed_time")
    private Instant completedTime;

    // Ghi chú công việc (VD: "Khách yêu cầu thêm 2 gối", "Đã kiểm tra minibar")
    @Column(name = "notes", length = 500)
    private String notes;

    @Column(name = "completion_notes", length = 500)
    private String completionNotes;
}
