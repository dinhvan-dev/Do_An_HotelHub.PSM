package com.hotelhub.housekeeping.service;

import com.hotelhub.booking.domain.Booking;

import com.hotelhub.housekeeping.dto.request.AssignTaskRequest;
import com.hotelhub.housekeeping.dto.request.CompleteTaskRequest;
import com.hotelhub.housekeeping.dto.request.CreateTaskRequest;
import com.hotelhub.housekeeping.dto.response.HousekeepingTaskResponse;
import com.hotelhub.housekeeping.dto.response.MinibarProduct;
import com.hotelhub.housekeeping.dto.response.RoomCleaningSummaryResponse;
import com.hotelhub.housekeeping.enums.TaskStatus;
import com.hotelhub.security.domain.CustomUserDetails;

import java.util.List;
import java.util.Map;


public interface HousekeepingService {

    // 1. Tự động tạo Task dọn phòng khi khách Check-out (Phục vụ Booking)
    void autoCreateCheckoutTask(String roomId);

    // 2. Tạo Task dọn phòng thủ công (Khi lễ tân muốn yêu cầu dọn phòng đột xuất)
    HousekeepingTaskResponse createTask(CreateTaskRequest request);

    // 3. Bắt đầu dọn phòng (PENDING -> IN_PROGRESS)
    HousekeepingTaskResponse startCleaning(String taskId, CustomUserDetails employee);

    // 4. Hoàn tất dọn phòng (IN_PROGRESS -> COMPLETED, đưa phòng về VACANT_CLEAN cho Booking)
    HousekeepingTaskResponse completeCleaning(String taskId, CompleteTaskRequest request, CustomUserDetails employee);

    HousekeepingTaskResponse assignTask(String taskId, AssignTaskRequest request);
    HousekeepingTaskResponse cancelTask(String taskId);

    List<MinibarProduct> getMinibarCatalog();
    List<HousekeepingTaskResponse> getMinibarChecks(String bookingId);
    List<HousekeepingTaskResponse> requestMinibarChecks(String bookingId);
    HousekeepingTaskResponse postMinibarCharges(String taskId);
    void recordGuestMinibar(Booking booking, List<String> roomIds, Map<String, Map<String, Integer>> minibarByRoom);
    void requireMinibarPosted(String bookingId, List<String> roomIds);

    // 5. Xem chi tiết task & Danh sách phòng cần dọn
    HousekeepingTaskResponse getTaskById(String taskId);
    List<HousekeepingTaskResponse> getTasks(TaskStatus status, Integer floor, String zoneId);

    // 6. Dashboard thống kê số phòng sạch/bẩn phục vụ Lễ tân điều phối phòng
    RoomCleaningSummaryResponse getCleaningSummary();
}
