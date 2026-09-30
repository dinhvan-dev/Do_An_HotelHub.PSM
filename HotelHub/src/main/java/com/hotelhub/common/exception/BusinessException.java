package com.hotelhub.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    /**
     * Khởi tạo ngoại lệ chỉ với ErrorCode (sử dụng message mặc định của ErrorCode)
     * Ví dụ: throw new BusinessException(ErrorCode.ROOM_NOT_AVAILABLE);
     */
    public BusinessException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }

    /**
     * Khởi tạo ngoại lệ với ErrorCode và thông báo chi tiết tùy biến (ghi đè message mặc định)
     * Ví dụ: throw new BusinessException(ErrorCode.ROOM_NOT_AVAILABLE, "Villa V101 đã được đặt trong ngày 02/09/2026");
     */
    public BusinessException(ErrorCode errorCode, String customMessage) {
        super(customMessage);
        this.errorCode = errorCode;
    }

    /**
     * Khởi tạo ngoại lệ kèm nguyên nhân gốc rễ (Root Cause) để giữ vết log (Stack Trace)
     */
    public BusinessException(ErrorCode errorCode, Throwable cause) {
        super(errorCode.getMessage(), cause);
        this.errorCode = errorCode;
    }

    /**
     * Khởi tạo ngoại lệ với ErrorCode, message chi tiết và nguyên nhân gốc
     */
    public BusinessException(ErrorCode errorCode, String customMessage, Throwable cause) {
        super(customMessage, cause);
        this.errorCode = errorCode;
    }

    /**
     * Tiện ích lấy nhanh mã trạng thái HTTP từ ErrorCode
     */
    public HttpStatus getHttpStatus() {
        return this.errorCode.getHttpStatus();
    }
}