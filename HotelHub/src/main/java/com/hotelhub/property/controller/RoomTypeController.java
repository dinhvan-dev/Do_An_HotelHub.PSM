package com.hotelhub.property.controller;

import com.hotelhub.common.response.ApiResponse;
import com.hotelhub.common.response.PageResponse;
import com.hotelhub.property.domain.RoomViewType;
import com.hotelhub.property.dto.request.roomtype.RoomTypeCreateRequest;
import com.hotelhub.property.dto.request.roomtype.RoomTypeUpdateRequest;
import com.hotelhub.property.dto.response.PublicRoomShowcaseResponse;
import com.hotelhub.property.dto.response.RoomTypeResponse;
import com.hotelhub.property.service.RoomService;
import com.hotelhub.property.service.RoomTypeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/v1/room-types")
@RequiredArgsConstructor
public class RoomTypeController {

    private final RoomTypeService roomTypeService;
    private final RoomService roomService;

    // =========================================================================
    // PUBLIC APIS (KHÁCH HÀNG & MỌI USER ĐỀU XEM ĐƯỢC)
    // =========================================================================

    @GetMapping
    public ApiResponse<List<RoomTypeResponse>> getActiveRoomTypes(
            @RequestParam(required = false) String roomCategoryId
    ) {
        return ApiResponse.success(roomTypeService.getActiveRoomTypes(roomCategoryId));
    }

    /**
     * Dùng Regex định dạng đúng 36 ký tự UUID để tránh xung đột với /filter và /admin
     */
    @GetMapping("/{id:[a-fA-F0-9\\-]{36}}")
    public ApiResponse<RoomTypeResponse> getRoomTypeById(@PathVariable String id) {
        return ApiResponse.success(roomTypeService.getRoomTypeById(id));
    }

    /**
     * Trưng bày công khai các phòng thực tế (số phòng, tầng, hướng nhìn, ảnh riêng) thuộc 1 Loại phòng
     */
    @GetMapping("/{id:[a-fA-F0-9\\-]{36}}/rooms")
    public ApiResponse<List<PublicRoomShowcaseResponse>> getPublicRoomsByRoomType(
            @PathVariable String id,
            @RequestParam(required = false) RoomViewType viewType
    ) {
        return ApiResponse.success(roomService.getPublicRoomShowcaseByRoomType(id, viewType));
    }

    @GetMapping("/code/{code}")
    public ApiResponse<RoomTypeResponse> getRoomTypeByCode(@PathVariable String code) {
        return ApiResponse.success(roomTypeService.getRoomTypeByCode(code));
    }

    @GetMapping("/filter")
    public ApiResponse<List<RoomTypeResponse>> filterRoomTypes(
            @RequestParam(required = false) String roomCategoryId,
            @RequestParam int adults,
            @RequestParam(defaultValue = "0") int children,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice
    ) {
        return ApiResponse.success(roomTypeService.filterRoomTypes(roomCategoryId, adults, children, minPrice, maxPrice));
    }

    // =========================================================================
    // ADMIN / MANAGER APIS (QUẢN TRỊ DANH MỤC)
    // =========================================================================

    @GetMapping("/admin")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ApiResponse<PageResponse<RoomTypeResponse>> getAllRoomTypes(
            @ParameterObject @PageableDefault(size = 20, sort = "basePrice", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        return ApiResponse.success(roomTypeService.getAllRoomTypes(pageable));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ApiResponse<RoomTypeResponse> createRoomType(@Valid @RequestBody RoomTypeCreateRequest request) {
        return ApiResponse.created("Tạo mới loại phòng thành công", roomTypeService.createRoomType(request));
    }

    @PutMapping("/{id:[a-fA-F0-9\\-]{36}}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ApiResponse<RoomTypeResponse> updateRoomType(
            @PathVariable String id,
            @Valid @RequestBody RoomTypeUpdateRequest request
    ) {
        return ApiResponse.success("Cập nhật loại phòng thành công", roomTypeService.updateRoomType(id, request));
    }

    @DeleteMapping("/{id:[a-fA-F0-9\\-]{36}}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> deleteRoomType(@PathVariable String id) {
        roomTypeService.deleteRoomType(id);
        return ApiResponse.ok("Xóa loại phòng thành công");
    }
}