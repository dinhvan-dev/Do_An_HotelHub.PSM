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
    ROOM_NOT_FOUND(6010, "Không tìm thấy phòng được chỉ định", HttpStatus.NOT_FOUND),
    TASK_ASSIGNED_TO_OTHER(6011, "Công việc đã được giao cho nhân viên khác", HttpStatus.FORBIDDEN),
    MINIBAR_CHECK_REQUIRED(6012, "Vui lòng ghi nhận minibar theo khai báo của khách trước khi trả phòng.", HttpStatus.CONFLICT),
    MINIBAR_CHANGED(6016, "Minibar đã được ghi vào hóa đơn. Vui lòng tải lại bảng kê trước khi thu tiền.", HttpStatus.CONFLICT),
    INVALID_MINIBAR_ITEMS(6013, "Kết quả kiểm minibar không hợp lệ", HttpStatus.BAD_REQUEST),
    INVALID_MINIBAR_BOOKING(6014, "Chỉ kiểm minibar cho đơn đang lưu trú có phòng được gán", HttpStatus.CONFLICT),
    INSPECTION_RESULT_REQUIRED(6015, "Cần xác nhận kết quả kiểm tra vệ sinh phòng", HttpStatus.BAD_REQUEST)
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
