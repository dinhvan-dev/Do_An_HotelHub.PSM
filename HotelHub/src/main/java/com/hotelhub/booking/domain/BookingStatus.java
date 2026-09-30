package com.hotelhub.booking.domain;

public enum BookingStatus {
    PENDING,        // Đang chờ xác nhận / chờ thanh toán tiền cọc
    CONFIRMED,      // Đã xác nhận giữ chỗ thành công
    CHECKED_IN,     // Khách đã nhận phòng
    CHECKED_OUT,    // Khách đã trả phòng
    CANCELLED,      // Đơn đã bị hủy
    NO_SHOW         // Khách không đến nhận phòng theo lịch
}