package com.hotelhub.booking.service;

import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.dto.request.*;
import com.hotelhub.common.response.PageResponse;
import com.hotelhub.booking.dto.response.BookingDetailResponse;
import com.hotelhub.booking.dto.response.BookingResponse;
import com.hotelhub.booking.dto.response.RoomAvailabilityResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.util.List;

public interface BookingService {

    /**
     * Tạo mới đơn đặt phòng (áp dụng Redisson Distributed Lock chống Overbooking)
     */
    BookingDetailResponse createBooking(BookingCreateRequest request);

    /**
     * Khách làm thủ tục nhận phòng (gán số phòng vật lý, chuyển phòng sang OCCUPIED)
     */
    BookingDetailResponse checkIn(String bookingId, CheckInRequest request);

    /**
     * Khách làm thủ tục trả phòng (chuyển phòng sang VACANT_DIRTY, cộng đêm tích lũy cho Guest)
     */
    BookingDetailResponse checkOut(String bookingId, CheckOutRequest request);

    /**
     * Hủy đơn đặt phòng (kèm lý do hủy)
     */
    BookingDetailResponse cancelBooking(String bookingId, BookingCancelRequest request);

    /**
     * Xem chi tiết đơn đặt phòng theo ID
     */
    BookingDetailResponse getBookingById(String id);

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

    /**
     * Lễ tân đánh dấu khách không đến nhận phòng (No-Show).
     * - Chuyển trạng thái CONFIRMED -> NO_SHOW
     * - Tự động giải phóng giữ chỗ của hạng phòng
     */
    BookingDetailResponse markNoShow(String bookingId, NoShowRequest request);

}