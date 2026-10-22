package com.hotelhub.housekeeping.controller;

import com.hotelhub.common.response.ApiResponse;
import com.hotelhub.housekeeping.dto.request.CompleteTaskRequest;
import com.hotelhub.housekeeping.dto.request.CreateTaskRequest;
import com.hotelhub.housekeeping.dto.response.HousekeepingTaskResponse;
import com.hotelhub.housekeeping.dto.response.RoomCleaningSummaryResponse;
import com.hotelhub.housekeeping.enums.TaskStatus;
import com.hotelhub.housekeeping.service.HousekeepingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/housekeeping")
@RequiredArgsConstructor
public class HousekeepingController {

    private final HousekeepingService housekeepingService;

    /**
     * 1. Tạo Task dọn phòng thủ công (Lễ tân / Quản lý tạo)
     */
    @PostMapping("/tasks")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<HousekeepingTaskResponse> createTask(@Valid @RequestBody CreateTaskRequest request) {
        return ApiResponse.created("Tạo công việc dọn phòng thành công", housekeepingService.createTask(request));
    }

    /**
     * 2. Nhân viên bắt đầu dọn phòng (PENDING -> IN_PROGRESS)
     */
    @PatchMapping("/tasks/{taskId}/start")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'HOUSEKEEPER')")
    public ApiResponse<HousekeepingTaskResponse> startCleaning(@PathVariable String taskId) {
        return ApiResponse.success("Đã bắt đầu dọn phòng", housekeepingService.startCleaning(taskId));
    }

    /**
     * 3. Nhân viên hoàn tất dọn phòng (IN_PROGRESS -> COMPLETED, mở phòng thành VACANT_CLEAN)
     */
    @PatchMapping("/tasks/{taskId}/complete")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'HOUSEKEEPER')")
    public ApiResponse<HousekeepingTaskResponse> completeCleaning(
            @PathVariable String taskId,
            @Valid @RequestBody(required = false) CompleteTaskRequest request) {
        return ApiResponse.success("Hoàn tất dọn phòng, phòng đã sẵn sàng đón khách",
                housekeepingService.completeCleaning(taskId, request));
    }

    /**
     * 4. Xem chi tiết 1 phiếu dọn phòng
     */
    @GetMapping("/tasks/{taskId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST', 'HOUSEKEEPER')")
    public ApiResponse<HousekeepingTaskResponse> getTaskById(@PathVariable String taskId) {
        return ApiResponse.success(housekeepingService.getTaskById(taskId));
    }

    /**
     * 5. Lấy danh sách công việc dọn phòng (hỗ trợ lọc theo ?status=...&floor=...)
     */
    @GetMapping("/tasks")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST', 'HOUSEKEEPER')")
    public ApiResponse<List<HousekeepingTaskResponse>> getTasks(
            @RequestParam(required = false) TaskStatus status,
            @RequestParam(required = false) Integer floor) {
        return ApiResponse.success(housekeepingService.getTasks(status, floor));
    }

    /**
     * 6. Thống kê nhanh số lượng phòng bẩn / sạch / đang dọn cho Dashboard
     */
    @GetMapping("/summary")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST', 'HOUSEKEEPER')")
    public ApiResponse<RoomCleaningSummaryResponse> getCleaningSummary() {
        return ApiResponse.success(housekeepingService.getCleaningSummary());
    }
}