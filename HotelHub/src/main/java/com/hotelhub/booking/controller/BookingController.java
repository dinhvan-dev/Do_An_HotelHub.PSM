package com.hotelhub.booking.controller;

import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.dto.request.*;
import com.hotelhub.booking.dto.response.AutoAssignSuggestionResponse;
import com.hotelhub.booking.dto.response.BookingDetailResponse;
import com.hotelhub.booking.dto.response.BookingResponse;
import com.hotelhub.booking.dto.response.BookingNotice;
import com.hotelhub.booking.dto.response.RoomAvailabilityResponse;
import com.hotelhub.booking.exception.BookingErrorCode;
import com.hotelhub.booking.service.BookingService;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.common.response.ApiResponse;
import com.hotelhub.common.response.PageResponse;
import com.hotelhub.security.domain.CustomUserDetails;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/bookings")
@RequiredArgsConstructor
public class BookingController {

    private final BookingService bookingService;

    // =========================================================================
    // 0. SELF-SERVICE DÀNH CHO TÀI KHOẢN KHÁCH HÀNG ĐÃ ĐĂNG NHẬP (/my)
    // (Đặt trước /{id} để không bị path variable nuốt đường dẫn)
    // =========================================================================

    @PostMapping("/my")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<BookingDetailResponse> createMyBooking(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @Valid @RequestBody GuestBookingCreateRequest request
    ) {
        return ApiResponse.created(
                "Đặt phòng thành công",
                bookingService.createGuestBooking(currentUser.getId(), request)
        );
    }

    @GetMapping("/my")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<PageResponse<BookingResponse>> getMyBookings(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @RequestParam(required = false) BookingStatus status,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ApiResponse.success(bookingService.getMyBookings(currentUser.getId(), status, pageable));
    }

    @GetMapping("/my/check-in-notices")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<List<BookingNotice>> getCheckInNotices(@AuthenticationPrincipal CustomUserDetails currentUser) {
        return ApiResponse.success(bookingService.getCheckInNotices(currentUser.getId()));
    }

    @GetMapping("/my/{id}")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<BookingDetailResponse> getMyBookingById(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable String id
    ) {
        return ApiResponse.success(bookingService.getMyBookingById(currentUser.getId(), id));
    }

    @PostMapping("/my/{id}/cancel")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<BookingDetailResponse> cancelMyBooking(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @PathVariable String id,
            @Valid @RequestBody BookingCancelRequest request
    ) {
        return ApiResponse.success(
                "Hủy đơn đặt phòng thành công",
                bookingService.cancelMyBooking(currentUser.getId(), id, request)
        );
    }

    // =========================================================================
    // 1. TRA CỨU PHÒNG TRỐNG & DANH SÁCH ĐƠN (LỄ TÂN / QUẢN LÝ)
    // =========================================================================

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<PageResponse<BookingResponse>> searchBookings(
            @ParameterObject BookingSearchCriteria criteria,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ApiResponse.success(bookingService.searchBookings(criteria, pageable));
    }

    /**
     * Tra cứu phòng trống: Cho phép cả nhân viên và khách ngoài web tra cứu, hỗ trợ lọc theo Hạng phòng
     */
    @GetMapping("/availability")
    public ApiResponse<List<RoomAvailabilityResponse>> checkAvailability(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkInDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkOutDate,
            @RequestParam(required = false) String roomCategoryId
    ) {
        if (checkInDate == null || checkOutDate == null || !checkOutDate.isAfter(checkInDate)) {
            throw new BusinessException(BookingErrorCode.INVALID_BOOKING_DATES);
        }
        return ApiResponse.success(bookingService.checkAvailability(checkInDate, checkOutDate, roomCategoryId));
    }

    @GetMapping("/code/{bookingCode}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<BookingDetailResponse> getBookingByCode(@PathVariable String bookingCode) {
        return ApiResponse.success(bookingService.getBookingByCode(bookingCode));
    }

    @GetMapping("/{id}/suggested-rooms")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<AutoAssignSuggestionResponse> suggestRoomsForBooking(@PathVariable String id) {
        return ApiResponse.success(bookingService.suggestRoomsForBooking(id));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<BookingDetailResponse> getBookingById(@PathVariable String id) {
        return ApiResponse.success(bookingService.getBookingById(id));
    }

    // =========================================================================
    // 2. TẠO MỚI ĐƠN ĐẶT PHÒNG (NHÂN VIÊN LỄ TÂN / QUẢN LÝ)
    // =========================================================================

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<BookingDetailResponse> createBooking(@Valid @RequestBody BookingCreateRequest request) {
        return ApiResponse.created("Tạo mới đơn đặt phòng thành công", bookingService.createBooking(request));
    }

    // =========================================================================
    // 3. QUY TRÌNH VẬN HÀNH: CHECK-IN, CHECK-OUT, HỦY ĐƠN & NO-SHOW
    // =========================================================================

    @PostMapping("/{id}/check-in")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<BookingDetailResponse> checkIn(
            @PathVariable String id,
            @Valid @RequestBody CheckInRequest request
    ) {
        return ApiResponse.success("Làm thủ tục nhận phòng (Check-in) thành công", bookingService.checkIn(id, request));
    }

    @PostMapping("/{id}/check-out")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER') or (hasRole('RECEPTIONIST') and #p1.supportsReceptionPayment())")
    public ApiResponse<BookingDetailResponse> checkOut(
            @PathVariable String id,
            @Valid @RequestBody CheckOutRequest request
    ) {
        return ApiResponse.success("Làm thủ tục trả phòng (Check-out) thành công", bookingService.checkOut(id, request));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<BookingDetailResponse> cancelBooking(
            @PathVariable String id,
            @Valid @RequestBody BookingCancelRequest request
    ) {
        return ApiResponse.success("Hủy đơn đặt phòng thành công", bookingService.cancelBooking(id, request));
    }

    @PostMapping("/{id}/no-show")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<BookingDetailResponse> markNoShow(
            @PathVariable String id,
            @Valid @RequestBody NoShowRequest request
    ) {
        return ApiResponse.success("Đã ghi nhận khách không đến nhận phòng (No-Show)",
                bookingService.markNoShow(id, request));
    }
}
