package com.hotelhub.booking.controller;

import com.hotelhub.booking.dto.request.*;
import com.hotelhub.booking.dto.response.BookingDetailResponse;
import com.hotelhub.booking.dto.response.BookingResponse;
import com.hotelhub.booking.dto.response.RoomAvailabilityResponse;
import com.hotelhub.booking.exception.BookingErrorCode;
import com.hotelhub.booking.service.BookingService;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.common.response.ApiResponse;
import com.hotelhub.common.response.PageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/bookings")
@RequiredArgsConstructor
public class BookingController {

    private final BookingService bookingService;


    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<PageResponse<BookingResponse>> searchBookings(
            @ParameterObject BookingSearchCriteria criteria,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ApiResponse.success(bookingService.searchBookings(criteria, pageable));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<BookingDetailResponse> getBookingById(@PathVariable String id) {
        return ApiResponse.success(bookingService.getBookingById(id));
    }

    @GetMapping("/code/{bookingCode}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<BookingDetailResponse> getBookingByCode(@PathVariable String bookingCode) {
        return ApiResponse.success(bookingService.getBookingByCode(bookingCode));
    }

    /**
     * Tra cứu phòng trống: Cho phép cả nhân viên và khách ngoài web tra cứu
     */
    @GetMapping("/availability")
    public ApiResponse<List<RoomAvailabilityResponse>> checkAvailability(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkInDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkOutDate
    ) {
        if (checkInDate == null || checkOutDate == null || !checkOutDate.isAfter(checkInDate)) {
            throw new BusinessException(BookingErrorCode.INVALID_BOOKING_DATES);
        }
        return ApiResponse.success(bookingService.checkAvailability(checkInDate, checkOutDate));
    }

    // =========================================================================
    // 2. TẠO MỚI ĐƠN ĐẶT PHÒNG
    // =========================================================================

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ApiResponse<BookingDetailResponse> createBooking(@Valid @RequestBody BookingCreateRequest request) {
        return ApiResponse.created("Tạo mới đơn đặt phòng thành công", bookingService.createBooking(request));
    }

    // =========================================================================
    // 3. QUY TRÌNH VẬN HÀNH: CHECK-IN, CHECK-OUT & HỦY ĐƠN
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
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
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

    /**
     * Đánh dấu khách không đến nhận phòng (No-Show) và giải phóng phòng giữ chỗ
     */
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