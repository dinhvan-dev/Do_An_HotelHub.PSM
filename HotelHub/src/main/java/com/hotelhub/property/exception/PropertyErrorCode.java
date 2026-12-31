package com.hotelhub.property.exception;

import com.hotelhub.common.exception.ErrorCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Mã lỗi riêng cho module Property (Quản lý cấu trúc khu nghỉ dưỡng: 2000 - 2099).
 */
@Getter
public enum PropertyErrorCode implements ErrorCode {

    ROOM_TYPE_NOT_FOUND(2002, "Không tìm thấy loại phòng yêu cầu", HttpStatus.NOT_FOUND),
    ROOM_NOT_FOUND(2003, "Không tìm thấy phòng yêu cầu", HttpStatus.NOT_FOUND),
    ROOM_NUMBER_ALREADY_EXISTS(2004, "Số phòng đã tồn tại trên hệ thống", HttpStatus.CONFLICT),
    INVALID_ROOM_STATUS_TRANSITION(2005, "Chuyển đổi trạng thái phòng không hợp lệ", HttpStatus.BAD_REQUEST),
    ROOM_TYPE_CODE_ALREADY_EXISTS(2007, "Mã loại phòng đã tồn tại trên hệ thống", HttpStatus.CONFLICT),
    CANNOT_DELETE_ACTIVE_ROOM(2008, "Không thể xóa phòng đang có khách, đang được đặt hoặc còn nhiệm vụ buồng phòng", HttpStatus.BAD_REQUEST),
    CANNOT_DELETE_ROOM_TYPE_IN_USE(2009, "Không thể xóa loại phòng vì vẫn còn phòng trực thuộc đang hoạt động", HttpStatus.BAD_REQUEST),
    CANNOT_CHANGE_ROOM_TYPE_WHEN_OCCUPIED(2010, "Không thể thay đổi loại phòng vì phòng đang có khách", HttpStatus.BAD_REQUEST),
    CANNOT_MANUALLY_OCCUPY_ROOM(2011, "Không thể thay đổi trạng thái phòng thành 'Có khách' thủ công", HttpStatus.BAD_REQUEST),
    MAINTENANCE_NOTE_REQUIRED(2012, "Ghi chú bảo trì bắt buộc khi chuyển sang trạng thái 'Đang bảo trì'", HttpStatus.BAD_REQUEST),
    ROOM_CATEGORY_NOT_FOUND(2013, "Không tìm thấy hạng phòng yêu cầu", HttpStatus.NOT_FOUND),
    ROOM_CATEGORY_CODE_ALREADY_EXISTS(2014, "Mã hạng phòng đã tồn tại trên hệ thống", HttpStatus.CONFLICT),
    CANNOT_DELETE_ROOM_CATEGORY_IN_USE(2015, "Không thể xóa hạng phòng vì vẫn còn loại phòng trực thuộc", HttpStatus.BAD_REQUEST),
    INVALID_IMAGE_FILE(2016, "Tệp ảnh không hợp lệ. Chỉ hỗ trợ định dạng JPG, PNG, WEBP hoặc GIF", HttpStatus.BAD_REQUEST),
    IMAGE_FILE_TOO_LARGE(2017, "Dung lượng ảnh vượt quá giới hạn cho phép (tối đa 10MB)", HttpStatus.PAYLOAD_TOO_LARGE),
    IMAGE_STORAGE_FAILED(2018, "Không thể lưu tệp ảnh lên máy chủ", HttpStatus.INTERNAL_SERVER_ERROR),
    IMAGE_BATCH_TOO_LARGE(2019, "Tổng dung lượng ảnh vượt quá 50 MB mỗi lần tải", HttpStatus.PAYLOAD_TOO_LARGE),
    RESORT_ZONE_NOT_FOUND(2020, "Không tìm thấy phân khu lưu trú", HttpStatus.NOT_FOUND),
    RESORT_ZONE_NAME_ALREADY_EXISTS(2021, "Tên phân khu đã tồn tại", HttpStatus.CONFLICT),
    FLOOR_REQUIRED_FOR_BUILDING(2022, "Phòng thuộc khu tòa nhà phải có số tầng", HttpStatus.BAD_REQUEST),
    ROOM_RESERVED(2023, "Hãy gán phòng khác cho đơn đang giữ phòng trước khi thay đổi thông tin này", HttpStatus.CONFLICT),
    CANNOT_DEACTIVATE_ROOM(2024, "Không thể ngừng hoạt động phòng đang có khách hoặc có nhiệm vụ buồng phòng", HttpStatus.CONFLICT),
    ROOM_TYPE_INACTIVE(2025, "Loại phòng đã ngừng hoạt động", HttpStatus.CONFLICT);

    private final int code;
    private final String message;
    private final HttpStatus httpStatus;

    PropertyErrorCode(int code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }
}
