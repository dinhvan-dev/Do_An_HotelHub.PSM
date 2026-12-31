package com.hotelhub.booking.domain;

import java.util.List;

public enum BookingStatus {
    PENDING,        // Đang chờ xác nhận / chờ thanh toán tiền cọc
    CONFIRMED,      // Đã xác nhận giữ chỗ thành công
    CHECKED_IN,     // Khách đã nhận phòng
    CHECKED_OUT,    // Khách đã trả phòng
    CANCELLED,      // Đơn đã bị hủy
    NO_SHOW;        // Khách không đến nhận phòng theo lịch

    public static final List<BookingStatus> HOLD_STATUSES = List.of(PENDING, CONFIRMED, CHECKED_IN);
}
