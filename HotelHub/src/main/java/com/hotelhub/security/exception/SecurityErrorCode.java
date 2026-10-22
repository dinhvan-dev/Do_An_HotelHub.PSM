package com.hotelhub.security.exception;

import com.hotelhub.common.exception.ErrorCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Mã lỗi riêng của module Security (1100 - 1199).
 */
@Getter
public enum SecurityErrorCode implements ErrorCode {

    UNAUTHENTICATED(1101, "Yêu cầu đăng nhập để thực hiện thao tác này", HttpStatus.UNAUTHORIZED),
    UNAUTHORIZED(1102, "Bạn không có quyền thực hiện thao tác này", HttpStatus.FORBIDDEN),
    INVALID_CREDENTIALS(1103, "Tên đăng nhập hoặc mật khẩu không chính xác", HttpStatus.UNAUTHORIZED),
    USER_NOT_FOUND(1104, "Không tìm thấy thông tin tài khoản người dùng", HttpStatus.NOT_FOUND),
    USER_ALREADY_EXISTS(1105, "Tên đăng nhập hoặc email đã tồn tại trong hệ thống", HttpStatus.CONFLICT),
    TOKEN_EXPIRED(1106, "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại", HttpStatus.UNAUTHORIZED),
    INVALID_TOKEN(1107, "Token xác thực không hợp lệ hoặc đã bị chỉnh sửa", HttpStatus.UNAUTHORIZED),
    ACCOUNT_LOCKED(1108, "Tài khoản của bạn đã bị khóa", HttpStatus.FORBIDDEN),
    ACCOUNT_DISABLED(1109, "Tài khoản đã bị vô hiệu hóa hoặc không còn hoạt động", HttpStatus.FORBIDDEN),
    PHONE_NUMBER_ALREADY_EXISTS(1110, "Số điện thoại đã được đăng ký bởi tài khoản khác", HttpStatus.CONFLICT),
    ;

    private final int code;
    private final String message;
    private final HttpStatus httpStatus;

    SecurityErrorCode(int code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }
}