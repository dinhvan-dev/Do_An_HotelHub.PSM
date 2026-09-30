package com.hotelhub.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Interface cơ sở cho tất cả mã lỗi trong hệ thống.
 * Cho phép mỗi module tự định nghĩa enum mã lỗi riêng mà vẫn đảm bảo tính đa hình.
 */
public interface ErrorCode {

    int getCode();

    String getMessage();

    HttpStatus getHttpStatus();
}