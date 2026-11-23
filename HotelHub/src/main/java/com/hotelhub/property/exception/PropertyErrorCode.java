package com.hotelhub.property.exception;

import com.hotelhub.common.exception.ErrorCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Mã lỗi riêng cho module Property (Quản lý cấu trúc khu nghỉ dưỡng: 2000 - 2099).
 */
@Getter
public enum PropertyErrorCode implements ErrorCode {

    ROOM_TYPE_NOT_FOUND(2002, "Không tìm thấy hạng căn/villa yêu cầu", HttpStatus.NOT_FOUND),
    ROOM_NOT_FOUND(2003, "Không tìm thấy căn lưu trú (Villa/Bungalow)", HttpStatus.NOT_FOUND),
    ROOM_NUMBER_ALREADY_EXISTS(2004, "Mã căn lưu trú đã tồn tại trên hệ thống", HttpStatus.CONFLICT),
    INVALID_ROOM_STATUS_TRANSITION(2005, "Chuyển đổi trạng thái căn lưu trú không hợp lệ", HttpStatus.BAD_REQUEST),
    ROOM_TYPE_CODE_ALREADY_EXISTS(2007, "Mã hạng căn/villa đã tồn tại trên hệ thống", HttpStatus.CONFLICT),
    CANNOT_DELETE_ACTIVE_ROOM(2008, "Không thể xóa căn lưu trú đang có khách hoặc đang được đặt", HttpStatus.BAD_REQUEST),
    CANNOT_DELETE_ROOM_TYPE_IN_USE(2009, "Không thể xóa loại phòng vì vẫn còn phòng trực thuộc đang hoạt động", HttpStatus.BAD_REQUEST),
    CANNOT_CHANGE_ROOM_TYPE_WHEN_OCCUPIED(2010, "Không thể thay đổi loại phòng vì căn lưu trú đang có khách", HttpStatus.BAD_REQUEST),
    CANNOT_MANUALLY_OCCUPY_ROOM(2011, "Không thể thay đổi trạng thái căn lưu trú thành 'Có khách' thủ công", HttpStatus.BAD_REQUEST),
    MAINTENANCE_NOTE_REQUIRED(2012, "Ghi chú bảo trì bắt buộc khi chuyển sang trạng thái 'Đang bảo trì'", HttpStatus.BAD_REQUEST),
    ROOM_CATEGORY_NOT_FOUND(2013, "Không tìm thấy hạng phòng yêu cầu", HttpStatus.NOT_FOUND),
    ROOM_CATEGORY_CODE_ALREADY_EXISTS(2014, "Mã hạng phòng đã tồn tại trên hệ thống", HttpStatus.CONFLICT),
    CANNOT_DELETE_ROOM_CATEGORY_IN_USE(2015, "Không thể xóa hạng phòng vì vẫn còn loại phòng trực thuộc", HttpStatus.BAD_REQUEST);

    private final int code;
    private final String message;
    private final HttpStatus httpStatus;

    PropertyErrorCode(int code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }
}