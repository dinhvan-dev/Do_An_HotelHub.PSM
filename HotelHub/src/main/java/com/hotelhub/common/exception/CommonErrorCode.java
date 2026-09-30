package com.hotelhub.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum CommonErrorCode implements ErrorCode {

    UNCATEGORIZED_EXCEPTION(1000, "Lỗi hệ thống không xác định", HttpStatus.INTERNAL_SERVER_ERROR),
    INVALID_REQUEST(1001, "Yêu cầu không hợp lệ hoặc dữ liệu đầu vào sai định dạng", HttpStatus.BAD_REQUEST),
    RESOURCE_NOT_FOUND(1002, "Không tìm thấy tài nguyên yêu cầu", HttpStatus.NOT_FOUND),
    OPTIMISTIC_LOCK_CONFLICT(1003, "Dữ liệu đã được cập nhật bởi một phiên thao tác khác, vui lòng thử lại", HttpStatus.CONFLICT),
    METHOD_NOT_ALLOWED(1004, "Phương thức HTTP không được hỗ trợ", HttpStatus.METHOD_NOT_ALLOWED),
    UNAUTHORIZED(1005, "Bạn không có quyền thực hiện thao tác này", HttpStatus.FORBIDDEN),
    UNAUTHENTICATED(1006, "Yêu cầu đăng nhập để thực hiện thao tác này", HttpStatus.UNAUTHORIZED);

    private final int code;
    private final String message;
    private final HttpStatus httpStatus;

    CommonErrorCode(int code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }
}