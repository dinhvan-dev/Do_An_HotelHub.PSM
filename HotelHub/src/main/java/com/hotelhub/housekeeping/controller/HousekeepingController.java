package com.hotelhub.housekeeping.controller;

import com.hotelhub.common.response.ApiResponse;
import com.hotelhub.housekeeping.dto.request.AssignTaskRequest;
import com.hotelhub.housekeeping.dto.request.CompleteTaskRequest;
import com.hotelhub.housekeeping.dto.request.CreateTaskRequest;
import com.hotelhub.housekeeping.dto.response.HousekeepingTaskResponse;
import com.hotelhub.housekeeping.dto.response.MinibarProduct;
import com.hotelhub.housekeeping.dto.response.RoomCleaningSummaryResponse;
import com.hotelhub.housekeeping.enums.TaskStatus;
import com.hotelhub.housekeeping.service.HousekeepingService;
import com.hotelhub.security.domain.CustomUserDetails;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
    @PreAuthorize("hasRole('HOUSEKEEPER')")
    public ApiResponse<HousekeepingTaskResponse> startCleaning(@PathVariable String taskId,
            @AuthenticationPrincipal CustomUserDetails employee) {
        return ApiResponse.success("Đã bắt đầu công việc", housekeepingService.startCleaning(taskId, employee));
    }

    /**
     * 3. Nhân viên hoàn tất dọn phòng (IN_PROGRESS -> COMPLETED, mở phòng thành VACANT_CLEAN)
     */
    @PatchMapping("/tasks/{taskId}/complete")
    @PreAuthorize("hasRole('HOUSEKEEPER')")
    public ApiResponse<HousekeepingTaskResponse> completeCleaning(
            @PathVariable String taskId,
            @AuthenticationPrincipal CustomUserDetails employee,
            @Valid @RequestBody(required = false) CompleteTaskRequest request) {
        return ApiResponse.success("Đã hoàn tất công việc",
                housekeepingService.completeCleaning(taskId, request, employee));
    }

    @PatchMapping("/tasks/{taskId}/assign")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<HousekeepingTaskResponse> assignTask(@PathVariable String taskId,
            @Valid @RequestBody AssignTaskRequest request) {
        return ApiResponse.success("Đã phân công", housekeepingService.assignTask(taskId, request));
    }

    @PatchMapping("/tasks/{taskId}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<HousekeepingTaskResponse> cancelTask(@PathVariable String taskId) {
        return ApiResponse.success("Đã hủy công việc", housekeepingService.cancelTask(taskId));
    }

    @GetMapping("/minibar/catalog")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST', 'HOUSEKEEPER')")
    public ApiResponse<List<MinibarProduct>> getMinibarCatalog() {
        return ApiResponse.success(housekeepingService.getMinibarCatalog());
    }

    @GetMapping("/bookings/{bookingId}/minibar-checks")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<List<HousekeepingTaskResponse>> getMinibarChecks(@PathVariable String bookingId) {
        return ApiResponse.success(housekeepingService.getMinibarChecks(bookingId));
    }

    @PostMapping("/bookings/{bookingId}/minibar-checks")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<List<HousekeepingTaskResponse>> requestMinibarChecks(@PathVariable String bookingId) {
        return ApiResponse.success("Đã gửi yêu cầu kiểm minibar", housekeepingService.requestMinibarChecks(bookingId));
    }

    @PatchMapping("/tasks/{taskId}/post-minibar")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<HousekeepingTaskResponse> postMinibar(@PathVariable String taskId) {
        return ApiResponse.success("Đã xác nhận bảng kê minibar", housekeepingService.postMinibarCharges(taskId));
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
     * Lấy danh sách công việc dọn phòng theo trạng thái, phân khu hoặc tầng.
     */
    @GetMapping("/tasks")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST', 'HOUSEKEEPER')")
    public ApiResponse<List<HousekeepingTaskResponse>> getTasks(
            @RequestParam(required = false) TaskStatus status,
            @RequestParam(required = false) Integer floor,
            @RequestParam(required = false) String zoneId) {
        return ApiResponse.success(housekeepingService.getTasks(status, floor, zoneId));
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
