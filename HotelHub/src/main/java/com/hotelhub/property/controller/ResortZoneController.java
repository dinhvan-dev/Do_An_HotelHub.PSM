package com.hotelhub.property.controller;

import com.hotelhub.common.response.ApiResponse;
import com.hotelhub.property.domain.ResortZone;
import com.hotelhub.property.dto.response.ResortZoneResponse;
import com.hotelhub.property.service.ResortZoneService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/resort-zones")
@RequiredArgsConstructor
public class ResortZoneController {

    private final ResortZoneService zoneService;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST', 'HOUSEKEEPER')")
    public ApiResponse<List<ResortZoneResponse>> list() {
        return ApiResponse.success(zoneService.list());
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ResortZoneResponse> create(@Valid @RequestBody CreateZoneRequest request) {
        return ApiResponse.created("Đã tạo phân khu", zoneService.create(request.name(), request.kind()));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ApiResponse<ResortZoneResponse> rename(@PathVariable String id, @Valid @RequestBody RenameZoneRequest request) {
        return ApiResponse.success("Đã đổi tên phân khu", zoneService.rename(id, request.name()));
    }

    public record CreateZoneRequest(
            @NotBlank @Size(max = 100) String name,
            @NotNull ResortZone.Kind kind
    ) {}

    public record RenameZoneRequest(@NotBlank @Size(max = 100) String name) {}
}
