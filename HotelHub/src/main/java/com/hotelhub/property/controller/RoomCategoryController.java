package com.hotelhub.property.controller;

import com.hotelhub.common.response.ApiResponse;
import com.hotelhub.common.response.PageResponse;
import com.hotelhub.property.dto.request.roomcategory.RoomCategoryCreateRequest;
import com.hotelhub.property.dto.request.roomcategory.RoomCategoryUpdateRequest;
import com.hotelhub.property.dto.response.RoomCategoryResponse;
import com.hotelhub.property.service.RoomCategoryService;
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
@RequestMapping("/api/v1/room-categories")
@RequiredArgsConstructor
public class RoomCategoryController {

    private final RoomCategoryService roomCategoryService;

    @GetMapping
    public ApiResponse<List<RoomCategoryResponse>> getActiveRoomCategories() {
        return ApiResponse.success(roomCategoryService.getActiveRoomCategories());
    }

    @GetMapping("/{id:[a-fA-F0-9\\-]{36}}")
    public ApiResponse<RoomCategoryResponse> getRoomCategoryById(@PathVariable String id) {
        return ApiResponse.success(roomCategoryService.getRoomCategoryById(id));
    }

    @GetMapping("/admin")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ApiResponse<PageResponse<RoomCategoryResponse>> getAllRoomCategories(
            @ParameterObject @PageableDefault(size = 20, sort = "tierLevel", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        return ApiResponse.success(roomCategoryService.getAllRoomCategories(pageable));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ApiResponse<RoomCategoryResponse> createRoomCategory(@Valid @RequestBody RoomCategoryCreateRequest request) {
        return ApiResponse.created("Tạo mới hạng phòng thành công", roomCategoryService.createRoomCategory(request));
    }

    @PutMapping("/{id:[a-fA-F0-9\\-]{36}}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ApiResponse<RoomCategoryResponse> updateRoomCategory(
            @PathVariable String id,
            @Valid @RequestBody RoomCategoryUpdateRequest request
    ) {
        return ApiResponse.success("Cập nhật hạng phòng thành công", roomCategoryService.updateRoomCategory(id, request));
    }

    @DeleteMapping("/{id:[a-fA-F0-9\\-]{36}}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> deleteRoomCategory(@PathVariable String id) {
        roomCategoryService.deleteRoomCategory(id);
        return ApiResponse.ok("Xóa hạng phòng thành công");
    }
}
