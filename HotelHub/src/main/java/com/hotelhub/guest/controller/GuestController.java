package com.hotelhub.guest.controller;

import com.hotelhub.security.domain.CustomUserDetails;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import com.hotelhub.booking.dto.response.BookingResponse;
import com.hotelhub.common.response.ApiResponse;
import com.hotelhub.common.response.PageResponse;
import com.hotelhub.guest.domain.IdType;
import com.hotelhub.guest.dto.request.GuestBlacklistRequest;
import com.hotelhub.guest.dto.request.GuestCreateRequest;
import com.hotelhub.guest.dto.request.GuestSearchCriteria;
import com.hotelhub.guest.dto.request.GuestUpdateRequest;
import com.hotelhub.guest.dto.response.GuestResponse;
import com.hotelhub.guest.service.GuestService;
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
@RequestMapping("/api/v1/guests")
@RequiredArgsConstructor
public class GuestController {

    private final GuestService guestService;

    // =========================================================================
    // 0. HỒ SƠ LƯU TRÚ CỦA CHÍNH TÀI KHOẢN ĐANG ĐĂNG NHẬP (GUEST SELF-SERVICE)
    // =========================================================================

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<GuestResponse> getMyGuestProfile(@AuthenticationPrincipal CustomUserDetails currentUser) {
        return ApiResponse.success(guestService.getGuestByUserId(currentUser.getId()));
    }

    // =========================================================================
    // 1. TÌM KIẾM & TRA CỨU HỒ SƠ KHÁCH HÀNG
    // =========================================================================

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<PageResponse<GuestResponse>> searchGuests(
            @ParameterObject GuestSearchCriteria criteria,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ApiResponse.success(guestService.searchGuests(criteria, pageable));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<GuestResponse> getGuestById(@PathVariable String id) {
        return ApiResponse.success(guestService.getGuestById(id));
    }

    /**
     * Tra cứu nhanh theo máy quét thẻ / định danh khách hàng tại quầy
     */
    @GetMapping("/lookup")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<GuestResponse> lookupGuest(
            @RequestParam IdType idType,
            @RequestParam String idNumber
    ) {
        return ApiResponse.success(guestService.getGuestByIdNumber(idType, idNumber));
    }

    // =========================================================================
    // 2. TẠO MỚI & CẬP NHẬT HỒ SƠ
    // =========================================================================

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<GuestResponse> createGuest(@Valid @RequestBody GuestCreateRequest request) {
        return ApiResponse.created("Tạo mới hồ sơ khách hàng thành công", guestService.createGuest(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<GuestResponse> updateGuest(
            @PathVariable String id,
            @Valid @RequestBody GuestUpdateRequest request
    ) {
        return ApiResponse.success("Cập nhật thông tin khách hàng thành công", guestService.updateGuest(id, request));
    }

    // =========================================================================
    // 3. QUẢN LÝ BLACKLIST (CHỈ DÀNH CHO MANAGER & ADMIN)
    // =========================================================================

    @PatchMapping("/{id}/blacklist")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ApiResponse<GuestResponse> blacklistGuest(
            @PathVariable String id,
            @Valid @RequestBody GuestBlacklistRequest request
    ) {
        return ApiResponse.success("Đã đưa khách hàng vào danh sách đen", guestService.blacklistGuest(id, request));
    }

    @DeleteMapping("/{id}/blacklist")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ApiResponse<GuestResponse> unblacklistGuest(@PathVariable String id) {
        return ApiResponse.success("Đã gỡ khách hàng khỏi danh sách đen", guestService.unblacklistGuest(id));
    }

    // =========================================================================
    // 4. XÓA MỀM HỒ SƠ (CHỈ DÀNH CHO MANAGER & ADMIN)
    // =========================================================================

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ApiResponse<Void> deleteGuest(@PathVariable String id) {
        guestService.deleteGuest(id);
        return ApiResponse.ok("Xóa hồ sơ khách hàng thành công");
    }

    @GetMapping("/lookup/phone")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<GuestResponse> lookupGuestByPhone(@RequestParam String phoneNumber) {
        return ApiResponse.success(guestService.getGuestByPhone(phoneNumber));
    }

    /**
     * Lấy toàn bộ lịch sử các lần đặt phòng của khách hàng
     */
    @GetMapping("/{id}/bookings")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<List<BookingResponse>> getBookingsByGuestId(@PathVariable String id) {
        return ApiResponse.success(guestService.getBookingsByGuestId(id));
    }
}