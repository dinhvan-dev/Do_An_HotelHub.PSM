package com.hotelhub.housekeeping.exception;

import com.hotelhub.common.exception.ErrorCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum HousekeepingErrorCode implements ErrorCode {

    TASK_NOT_FOUND(6001, "Không tìm thấy nhiệm vụ dọn phòng", HttpStatus.NOT_FOUND),
    ROOM_ALREADY_HAS_ACTIVE_TASK(6002, "Phòng này đã có nhiệm vụ dọn dẹp đang chờ hoặc đang thực hiện", HttpStatus.CONFLICT),
    STAFF_NOT_FOUND(6003, "Không tìm thấy nhân viên được phân công", HttpStatus.NOT_FOUND),
    STAFF_NOT_HOUSEKEEPING_ROLE(6004, "Nhân viên được phân công không có vai trò buồng phòng", HttpStatus.BAD_REQUEST),
    INVALID_TASK_STATUS_TRANSITION(6005, "Không thể chuyển đổi trạng thái công việc theo thao tác này", HttpStatus.BAD_REQUEST),
    TASK_ALREADY_COMPLETED(6006, "Nhiệm vụ dọn phòng này đã hoàn tất trước đó", HttpStatus.BAD_REQUEST),
    TASK_ALREADY_CANCELLED(6007, "Nhiệm vụ dọn phòng này đã bị hủy bỏ", HttpStatus.BAD_REQUEST),
    CANNOT_CANCEL_COMPLETED_TASK(6008, "Không thể hủy nhiệm vụ dọn phòng đã hoàn thành", HttpStatus.BAD_REQUEST),
    ROOM_NOT_DIRTY(6009, "Phòng hiện tại đang sạch, không cần tạo dọn phòng trả", HttpStatus.BAD_REQUEST),
    ROOM_NOT_FOUND(6010, "Không tìm thấy phòng được chỉ định", HttpStatus.NOT_FOUND)
    ;

    private final int code;
    private final String message;
    private final HttpStatus httpStatus;

    HousekeepingErrorCode(int code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }
}