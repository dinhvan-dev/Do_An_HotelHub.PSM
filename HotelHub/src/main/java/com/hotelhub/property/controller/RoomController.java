package com.hotelhub.property.controller;

import com.hotelhub.common.response.ApiResponse;
import com.hotelhub.common.response.PageResponse;
import com.hotelhub.property.domain.RoomStatus;
import com.hotelhub.property.dto.request.RoomStatusUpdateRequest;
import com.hotelhub.property.dto.request.room.RoomRequest;
import com.hotelhub.property.dto.response.FloorPlanResponse;
import com.hotelhub.property.dto.response.RoomResponse;
import com.hotelhub.property.dto.response.RoomSummaryResponse;
import com.hotelhub.property.service.RoomService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/rooms")
@RequiredArgsConstructor
public class RoomController {

    private final RoomService roomService;

    // =========================================================================
    // 1. DASHBOARD & SƠ ĐỒ PHÒNG THEO TẦNG (VẬN HÀNH LỄ TÂN & BUỒNG PHÒNG)
    // (ĐẶT CÁC ĐƯỜNG DẪN CỤ THỂ LÊN ĐẦU ĐỂ TRÁNH XUNG ĐỘT VỚI /{id})
    // =========================================================================

    /**
     * Thống kê nhanh trạng thái buồng phòng (Tổng số phòng, phòng sạch, bẩn, đang ở, bảo trì, tỷ lệ lấp đầy)
     */
    @GetMapping("/summary")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST', 'HOUSEKEEPER')")
    public ApiResponse<RoomSummaryResponse> getRoomSummary() {
        return ApiResponse.success(roomService.getRoomSummary());
    }

    /**
     * Sơ đồ phòng trực quan theo Tầng (Floor Plan / Room Matrix)
     * - Hỗ trợ lọc tùy chọn theo trạng thái phòng, hạng phòng hoặc xem riêng 1 tầng
     */
    @GetMapping("/floor-plan")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST', 'HOUSEKEEPER')")
    public ApiResponse<List<FloorPlanResponse>> getFloorPlan(
            @RequestParam(required = false) RoomStatus status,
            @RequestParam(required = false) String roomTypeId,
            @RequestParam(required = false) Integer floor
    ) {
        return ApiResponse.success(roomService.getFloorPlan(status, roomTypeId, floor));
    }

    /**
     * Lấy danh sách các phòng trống sạch theo Hạng phòng (dùng để gán phòng lúc Check-in)
     */
    @GetMapping("/available")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<List<RoomResponse>> getAvailableRooms(@RequestParam String roomTypeId) {
        return ApiResponse.success(roomService.getAvailableRoomsByRoomType(roomTypeId));
    }

    /**
     * Tìm kiếm phòng theo số phòng vật lý (Ví dụ: 101, 202, 305)
     */
    @GetMapping("/number/{roomNumber}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST', 'HOUSEKEEPER')")
    public ApiResponse<RoomResponse> getRoomByNumber(@PathVariable String roomNumber) {
        return ApiResponse.success(roomService.getRoomByNumber(roomNumber));
    }

    /**
     * Tìm kiếm danh sách phòng phân trang theo bộ lọc đa tiêu chí
     */
    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST', 'HOUSEKEEPER')")
    public ApiResponse<PageResponse<RoomResponse>> searchRooms(
            @RequestParam(required = false) RoomStatus status,
            @RequestParam(required = false) Integer floor,
            @RequestParam(required = false) String roomTypeId,
            @RequestParam(required = false) String zoneId,
            @ParameterObject @PageableDefault(size = 20, sort = {"floor", "roomNumber"}, direction = Sort.Direction.ASC) Pageable pageable
    ) {
        return ApiResponse.success(roomService.searchRooms(status, floor, roomTypeId, zoneId, pageable));
    }

    /**
     * Xem chi tiết phòng theo ID (Đặt sau các đường dẫn cụ thể để tránh nuốt URL)
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST', 'HOUSEKEEPER')")
    public ApiResponse<RoomResponse> getRoomById(@PathVariable String id) {
        return ApiResponse.success(roomService.getRoomById(id));
    }

    // =========================================================================
    // 2. VẬN HÀNH BUỒNG PHÒNG & BẢO TRÌ
    // =========================================================================

    /**
     * Cập nhật trạng thái phòng (VACANT_CLEAN, VACANT_DIRTY, MAINTENANCE)
     */
    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST', 'HOUSEKEEPER')")
    public ApiResponse<RoomResponse> updateRoomStatus(
            @PathVariable String id,
            @Valid @RequestBody RoomStatusUpdateRequest request
    ) {
        return ApiResponse.success("Cập nhật trạng thái phòng thành công", roomService.updateRoomStatus(id, request));
    }

    // =========================================================================
    // 3. QUẢN TRỊ CƠ SỞ VẬT CHẤT (ADMIN & MANAGER)
    // =========================================================================

    /**
     * Tạo mới phòng vật lý
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ApiResponse<RoomResponse> createRoom(@Valid @RequestBody RoomRequest request) {
        return ApiResponse.created("Tạo mới phòng thành công", roomService.createRoom(request));
    }

    /**
     * Chỉnh sửa thông tin phòng vật lý
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ApiResponse<RoomResponse> updateRoom(
            @PathVariable String id,
            @Valid @RequestBody RoomRequest request
    ) {
        return ApiResponse.success("Cập nhật thông tin phòng thành công", roomService.updateRoom(id, request));
    }

    /**
     * Xóa mềm phòng vật lý
     */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ApiResponse<Void> deleteRoom(@PathVariable String id) {
        roomService.deleteRoom(id);
        return ApiResponse.ok("Xóa phòng thành công");
    }
}
