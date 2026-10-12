package com.hotelhub.booking.mapper;

import com.hotelhub.booking.domain.Booking;
import com.hotelhub.booking.domain.BookingItem;
import com.hotelhub.booking.dto.response.BookingDetailResponse;
import com.hotelhub.booking.dto.response.BookingItemResponse;
import com.hotelhub.booking.dto.response.BookingResponse;
import org.hibernate.Hibernate;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Mapper(
        componentModel = "spring",
        unmappedTargetPolicy = ReportingPolicy.IGNORE
)
public interface BookingMapper {

    // =========================================================================
    // 1. ÁNH XẠ DANH SÁCH BẢNG (BOOKING RESPONSE)
    // =========================================================================

    @Mapping(source = "bookingId", target = "bookingId")
    @Mapping(source = "bookingId", target = "id")
    @Mapping(target = "totalNights", expression = "java(calculateNights(booking.getCheckInDate(), booking.getCheckOutDate()))")
    @Mapping(target = "totalRooms", expression = "java(calculateTotalRooms(booking))")
    @Mapping(target = "guestName", ignore = true)
    @Mapping(target = "guestPhone", ignore = true)
    BookingResponse toResponse(Booking booking);

    List<BookingResponse> toResponseList(List<Booking> bookings);

    // =========================================================================
    // 2. ÁNH XẠ CHI TIẾT ĐƠN ĐẶT PHÒNG (BOOKING DETAIL RESPONSE)
    // =========================================================================

    @Mapping(source = "bookingId", target = "bookingId")
    @Mapping(source = "bookingId", target = "id")
    @Mapping(target = "totalNights", expression = "java(calculateNights(booking.getCheckInDate(), booking.getCheckOutDate()))")
    @Mapping(target = "guestName", ignore = true)
    @Mapping(target = "guestPhone", ignore = true)
    @Mapping(target = "guestEmail", ignore = true)
    BookingDetailResponse toDetailResponse(Booking booking);

    // =========================================================================
    // 3. ÁNH XẠ TỪNG PHÒNG TRONG ĐƠN (BOOKING ITEM RESPONSE)
    // =========================================================================

    @Mapping(source = "bookingItemId", target = "bookingItemId")
    @Mapping(source = "bookingItemId", target = "id")
    @Mapping(target = "roomTypeName", ignore = true)
    @Mapping(target = "roomNumber", ignore = true)
    BookingItemResponse toItemResponse(BookingItem item);

    List<BookingItemResponse> toItemResponseList(List<BookingItem> items);

    // =========================================================================
    // HELPER METHODS AN TOÀN TUYỆT ĐỐI (NULL-SAFE & LAZY-SAFE)
    // =========================================================================

    default Integer calculateNights(LocalDate checkIn, LocalDate checkOut) {
        if (checkIn == null || checkOut == null) {
            return 0;
        }
        return (int) ChronoUnit.DAYS.between(checkIn, checkOut);
    }

    /**
     * VŨ KHÍ DIỆT LAZY INITIALIZATION EXCEPTION:
     * Chỉ lấy size khi collection đã được nạp vào session.
     * Tuyệt đối không tự ý gọi DB ngầm làm sập ứng dụng!
     */
    default Integer calculateTotalRooms(Booking booking) {
        if (booking == null || !Hibernate.isInitialized(booking.getItems()) || booking.getItems() == null) {
            return 0;
        }
        return booking.getItems().size();
    }
}