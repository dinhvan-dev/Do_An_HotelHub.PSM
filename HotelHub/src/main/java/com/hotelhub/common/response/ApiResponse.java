package com.hotelhub.common.response;

import com.hotelhub.common.exception.ErrorCode;
import lombok.*;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiResponse<T> {
    private boolean success;
    private int code;
    private String message;
    private T data;

    @Builder.Default
    private Instant timestamp = Instant.now();

    public static <T> ApiResponse<T> success(T data) {
        return ApiResponse.<T>builder()
                .success(true)
                .code(200)
                .message("Thao tác thành công")
                .data(data)
                .build();
    }
    /**
     * Trả về thành công kèm thông báo tùy biến và dữ liệu
     */
    public static <T> ApiResponse<T> success(String message, T data) {
        return ApiResponse.<T>builder()
                .success(true)
                .code(200)
                .message(message)
                .data(data)
                .build();
    }
    /**
     * Trả về thành công không kèm dữ liệu (dành cho API xóa, kích hoạt, đổi trạng thái)
     */
    public static <T> ApiResponse<T> ok() {
        return ApiResponse.<T>builder()
                .success(true)
                .code(200)
                .message("Thao tác thành công")
                .build();
    }
    /**
     * Trả về thành công không kèm dữ liệu với thông điệp cụ thể
     */
    public static <T> ApiResponse<T> ok(String message) {
        return ApiResponse.<T>builder()
                .success(true)
                .code(200)
                .message(message)
                .build();
    }
    // =========================================================================
    // 2. NHÓM PHƯƠNG THỨC TẠO MỚI THÀNH CÔNG (CREATED - HTTP 201)
    // =========================================================================
    /**
     * Dùng khi tạo mới thành công tài nguyên (Booking, Villa, Khách hàng...)
     */
    public static <T> ApiResponse<T> created(T data) {
        return ApiResponse.<T>builder()
                .success(true)
                .code(201)
                .message("Tạo mới thành công")
                .data(data)
                .build();
    }
    public static <T> ApiResponse<T> created(String message, T data) {
        return ApiResponse.<T>builder()
                .success(true)
                .code(201)
                .message(message)
                .data(data)
                .build();
    }
    // =========================================================================
    // 3. NHÓM PHƯƠNG THỨC BÁO LỖI (ERROR) - KẾT NỐI VỚI ErrorCode
    // =========================================================================
    /**
     * Báo lỗi dựa theo Enum ErrorCode có sẵn
     */
    public static <T> ApiResponse<T> error(ErrorCode errorCode) {
        return ApiResponse.<T>builder()
                .success(false)
                .code(errorCode.getCode())
                .message(errorCode.getMessage())
                .build();
    }
    /**
     * Báo lỗi theo ErrorCode nhưng tùy biến lại thông điệp chi tiết hơn
     */
    public static <T> ApiResponse<T> error(ErrorCode errorCode, String customMessage) {
        return ApiResponse.<T>builder()
                .success(false)
                .code(errorCode.getCode())
                .message(customMessage)
                .build();
    }
    /**
     * Báo lỗi kèm theo thông tin chi tiết (ví dụ: Map các trường bị lỗi Validation @Valid)
     */
    public static <T> ApiResponse<T> error(ErrorCode errorCode, T errorDetails) {
        return ApiResponse.<T>builder()
                .success(false)
                .code(errorCode.getCode())
                .message(errorCode.getMessage())
                .data(errorDetails)
                .build();
    }
    /**
     * Báo lỗi tùy chỉnh trực tiếp mã code và thông điệp
     */
    public static <T> ApiResponse<T> error(int code, String message) {
        return ApiResponse.<T>builder()
                .success(false)
                .code(code)
                .message(message)
                .build();
    }
}
