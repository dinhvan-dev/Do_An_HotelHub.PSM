package com.hotelhub.property.controller;

import com.hotelhub.common.response.ApiResponse;
import com.hotelhub.common.response.PageResponse;
import com.hotelhub.property.domain.RoomStatus;
import com.hotelhub.property.dto.request.room.RoomRequest;
import com.hotelhub.property.dto.request.RoomStatusUpdateRequest;
import com.hotelhub.property.dto.response.RoomResponse;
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
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/rooms")
@RequiredArgsConstructor
public class RoomController {

    private final RoomService roomService;

    // =========================================================================
    // 1. TRUY VẤN & TÌM KIẾM PHÒNG (DÀNH CHO NHÂN VIÊN VẬN HÀNH)
    // =========================================================================

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST', 'HOUSEKEEPER')")
    public ApiResponse<PageResponse<RoomResponse>> searchRooms(
            @RequestParam(required = false) RoomStatus status,
            @RequestParam(required = false) Integer floor,
            @RequestParam(required = false) UUID roomTypeId,
            @ParameterObject @PageableDefault(size = 20, sort = "roomNumber", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        return ApiResponse.success(roomService.searchRooms(status, floor, roomTypeId, pageable));
    }

    @GetMapping("/{id:[a-fA-F0-9\\-]{36}}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST', 'HOUSEKEEPER')")
    public ApiResponse<RoomResponse> getRoomById(@PathVariable UUID id) {
        return ApiResponse.success(roomService.getRoomById(id));
    }

    @GetMapping("/number/{roomNumber}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST', 'HOUSEKEEPER')")
    public ApiResponse<RoomResponse> getRoomByNumber(@PathVariable String roomNumber) {
        return ApiResponse.success(roomService.getRoomByNumber(roomNumber));
    }

    @GetMapping("/available")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<List<RoomResponse>> getAvailableRooms(@RequestParam UUID roomTypeId) {
        return ApiResponse.success(roomService.getAvailableRoomsByRoomType(roomTypeId));
    }

    // =========================================================================
    // 2. VẬN HÀNH BUỒNG PHÒNG (HOUSEKEEPING)
    // =========================================================================

    @PatchMapping("/{id:[a-fA-F0-9\\-]{36}}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST', 'HOUSEKEEPER')")
    public ApiResponse<RoomResponse> updateRoomStatus(
            @PathVariable UUID id,
            @Valid @RequestBody RoomStatusUpdateRequest request
    ) {
        return ApiResponse.success("Cập nhật trạng thái phòng thành công", roomService.updateRoomStatus(id, request));
    }

    // =========================================================================
    // 3. QUẢN TRỊ CƠ SỞ VẬT CHẤT (ADMIN & MANAGER)
    // =========================================================================

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ApiResponse<RoomResponse> createRoom(@Valid @RequestBody RoomRequest request) {
        return ApiResponse.created("Tạo mới phòng thành công", roomService.createRoom(request));
    }

    @PutMapping("/{id:[a-fA-F0-9\\-]{36}}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ApiResponse<RoomResponse> updateRoom(
            @PathVariable UUID id,
            @Valid @RequestBody RoomRequest request
    ) {
        return ApiResponse.success("Cập nhật thông tin phòng thành công", roomService.updateRoom(id, request));
    }

    @DeleteMapping("/{id:[a-fA-F0-9\\-]{36}}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ApiResponse<Void> deleteRoom(@PathVariable UUID id) {
        roomService.deleteRoom(id);
        return ApiResponse.ok("Xóa phòng thành công");
    }
}