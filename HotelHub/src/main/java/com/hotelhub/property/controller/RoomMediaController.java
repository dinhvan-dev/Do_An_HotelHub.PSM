package com.hotelhub.property.controller;

import com.hotelhub.common.response.ApiResponse;
import com.hotelhub.property.dto.response.RoomImageUploadResponse;
import com.hotelhub.property.service.RoomImageStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1/property-media")
@RequiredArgsConstructor
public class RoomMediaController {

    private final RoomImageStorageService roomImageStorageService;

    /**
     * Tải lên 1 ảnh đại diện / ảnh phòng (JPG, PNG, WEBP, GIF; tối đa 10MB)
     */
    @PostMapping("/room-images")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ApiResponse<RoomImageUploadResponse> uploadRoomImage(@RequestParam("file") MultipartFile file) {
        return ApiResponse.created("Tải ảnh phòng lên thành công", roomImageStorageService.storeImage(file));
    }

    /**
     * Tải lên nhiều ảnh cùng lúc cho thư viện ảnh (Gallery) phòng / loại phòng
     */
    @PostMapping("/room-images/batch")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ApiResponse<List<RoomImageUploadResponse>> uploadRoomImagesBatch(@RequestParam("files") List<MultipartFile> files) {
        return ApiResponse.created("Tải danh sách ảnh phòng lên thành công", roomImageStorageService.storeImages(files));
    }
}
