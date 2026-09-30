package com.hotelhub.booking.service;

import com.hotelhub.common.response.PageResponse;
import com.hotelhub.booking.dto.request.BookingCancelRequest;
import com.hotelhub.booking.dto.request.BookingCreateRequest;
import com.hotelhub.booking.dto.request.BookingSearchCriteria;
import com.hotelhub.booking.dto.request.CheckInRequest;
import com.hotelhub.booking.dto.request.CheckOutRequest;
import com.hotelhub.booking.dto.response.BookingDetailResponse;
import com.hotelhub.booking.dto.response.BookingResponse;
import com.hotelhub.booking.dto.response.RoomAvailabilityResponse;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface BookingService {

    /**
     * Tạo mới đơn đặt phòng (áp dụng Redisson Distributed Lock chống Overbooking)
     */
    BookingDetailResponse createBooking(BookingCreateRequest request);

    /**
     * Khách làm thủ tục nhận phòng (gán số phòng vật lý, chuyển phòng sang OCCUPIED)
     */
    BookingDetailResponse checkIn(UUID bookingId, CheckInRequest request);

    /**
     * Khách làm thủ tục trả phòng (chuyển phòng sang VACANT_DIRTY, cộng đêm tích lũy cho Guest)
     */
    BookingDetailResponse checkOut(UUID bookingId, CheckOutRequest request);

    /**
     * Hủy đơn đặt phòng (kèm lý do hủy)
     */
    BookingDetailResponse cancelBooking(UUID bookingId, BookingCancelRequest request);

    /**
     * Xem chi tiết đơn đặt phòng theo ID
     */
    BookingDetailResponse getBookingById(UUID id);

    /**
     * Xem chi tiết đơn đặt phòng theo mã booking hiển thị (VD: BK-20261010-8921)
     */
    BookingDetailResponse getBookingByCode(String bookingCode);

    /**
     * Tìm kiếm và phân trang đơn đặt phòng cho Lễ tân
     */
    PageResponse<BookingResponse> searchBookings(BookingSearchCriteria criteria, Pageable pageable);

    /**
     * Tra cứu tình trạng phòng trống và giá theo khoảng ngày
     */
    List<RoomAvailabilityResponse> checkAvailability(LocalDate checkInDate, LocalDate checkOutDate);
}