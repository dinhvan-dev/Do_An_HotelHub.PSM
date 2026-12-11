package com.hotelhub.booking.exception;

import com.hotelhub.common.exception.ErrorCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Mã lỗi riêng cho module Booking (Vòng đời đặt phòng & giữ chỗ: 3000 - 3099).
 */
@Getter
public enum BookingErrorCode implements ErrorCode {

    BOOKING_NOT_FOUND(3001, "Không tìm thấy đơn đặt phòng", HttpStatus.NOT_FOUND),
    INVALID_BOOKING_DATES(3002, "Khoảng thời gian nhận - trả phòng không hợp lệ", HttpStatus.BAD_REQUEST),
    EXCEEDS_MAX_CAPACITY(3003, "Số lượng khách vượt quá sức chứa tối đa của hạng phòng", HttpStatus.BAD_REQUEST),
    ROOM_NOT_AVAILABLE(3004, "Hạng phòng đã hết phòng trống trong khoảng thời gian đã chọn", HttpStatus.CONFLICT),
    BOOKING_CONCURRENT_LOCK_FAILED(3005, "Phòng đang được giữ chỗ bởi khách khác, vui lòng thử lại sau giây lát", HttpStatus.CONFLICT),
    BOOKING_EXPIRED(3006, "Đơn đặt phòng đã hết hạn giữ chỗ do quá thời gian thanh toán cọc", HttpStatus.BAD_REQUEST),
    INVALID_BOOKING_STATUS_TRANSITION(3007, "Không thể chuyển đổi trạng thái đơn đặt phòng theo thao tác này", HttpStatus.BAD_REQUEST),
    BOOKING_CANNOT_BE_CANCELLED(3008, "Đơn đặt phòng không đủ điều kiện để hủy theo chính sách của resort", HttpStatus.BAD_REQUEST),
    DEPOSIT_AMOUNT_INVALID(3009, "Số tiền đặt cọc không hợp lệ", HttpStatus.BAD_REQUEST),
    BOOKING_NOT_SETTLED(3010, "Đơn đặt phòng chưa hoàn tất thanh toán hóa đơn. Vui lòng thu đủ tiền trước khi Check-out", HttpStatus.BAD_REQUEST);

    private final int code;
    private final String message;
    private final HttpStatus httpStatus;

    BookingErrorCode(int code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }
}
