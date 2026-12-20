package com.hotelhub.booking.service;

import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.dto.request.*;
import com.hotelhub.booking.dto.response.AutoAssignSuggestionResponse;
import com.hotelhub.common.response.PageResponse;
import com.hotelhub.booking.dto.response.BookingDetailResponse;
import com.hotelhub.booking.dto.response.BookingResponse;
import com.hotelhub.booking.dto.response.BookingNotice;
import com.hotelhub.booking.dto.response.RoomAvailabilityResponse;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public interface BookingService {

    /**
     * Tạo mới đơn đặt phòng (dành cho nhân viên Lễ tân / Quản lý / Admin)
     */
    BookingDetailResponse createBooking(BookingCreateRequest request);

    /**
     * Tạo mới đơn đặt phòng trực tuyến cho tài khoản Khách hàng (ROLE_GUEST)
     */
    BookingDetailResponse createGuestBooking(String userId, GuestBookingCreateRequest request);

    BookingDetailResponse confirmGuestBooking(String userId, GuestBookingCreateRequest request, String draftId,
                                              BigDecimal expectedTotal);

    /**
     * Danh sách đơn đặt phòng của chính tài khoản đang đăng nhập
     */
    List<BookingNotice> getCheckInNotices(String userId);

    PageResponse<BookingResponse> getMyBookings(String userId, BookingStatus status, Pageable pageable);

    /**
     * Chi tiết 1 đơn đặt phòng thuộc sở hữu của tài khoản đang đăng nhập
     */
    BookingDetailResponse getMyBookingById(String userId, String bookingId);

    /**
     * Khách hàng tự hủy đơn đặt phòng của chính mình (PENDING / CONFIRMED)
     */
    BookingDetailResponse cancelMyBooking(String userId, String bookingId, BookingCancelRequest request);

    /**
     * Gợi ý phân bổ phòng vật lý thông minh (Smart Auto-Assign) tại thời điểm Check-in
     */
    AutoAssignSuggestionResponse suggestRoomsForBooking(String bookingId);

    /**
     * Khách làm thủ tục nhận phòng (gán số phòng vật lý, chuyển phòng sang OCCUPIED)
     */
    BookingDetailResponse checkIn(String bookingId, CheckInRequest request);

    /**
     * Khách làm thủ tục trả phòng (chuyển phòng sang VACANT_DIRTY, cộng đêm tích lũy cho Guest)
     */
    BookingDetailResponse checkOut(String bookingId, CheckOutRequest request);

    void prepareCheckoutForSettlement(String bookingId, Map<String, Map<String, Integer>> minibarByRoom);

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
     * Tra cứu tình trạng phòng trống và giá theo khoảng ngày (hỗ trợ lọc theo Hạng phòng)
     */
    List<RoomAvailabilityResponse> checkAvailability(LocalDate checkInDate, LocalDate checkOutDate, String roomCategoryId);

    /**
     * Lễ tân đánh dấu khách không đến nhận phòng (No-Show).
     */
    BookingDetailResponse markNoShow(String bookingId, NoShowRequest request);

}
