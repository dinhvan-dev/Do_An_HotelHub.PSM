package com.hotelhub.assistant.exception;

import com.hotelhub.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public enum AssistantErrorCode implements ErrorCode {
    INVALID_MESSAGE(9001, "Tin nhắn không hợp lệ hoặc quá dài", HttpStatus.BAD_REQUEST),
    INVALID_SEARCH(9002, "Thông tin ngày ở, số khách hoặc ngân sách không hợp lệ", HttpStatus.BAD_REQUEST),
    CONVERSATION_NOT_FOUND(9003, "Không tìm thấy cuộc hội thoại", HttpStatus.NOT_FOUND),
    AI_UNAVAILABLE(9004, "Trợ lý hiện chưa thể phản hồi, vui lòng thử lại", HttpStatus.BAD_GATEWAY),
    ROOM_UNAVAILABLE(9005, "Phòng không còn phù hợp hoặc không còn trống", HttpStatus.CONFLICT),
    DRAFT_NOT_FOUND(9006, "Bản nháp không tồn tại hoặc đã hết hạn", HttpStatus.NOT_FOUND),
    TOO_MANY_REQUESTS(9007, "Bạn gửi yêu cầu quá nhanh, vui lòng thử lại sau", HttpStatus.TOO_MANY_REQUESTS),
    CONVERSATION_BUSY(9008, "Đang xử lý yêu cầu trước đó", HttpStatus.CONFLICT),
    STORAGE_UNAVAILABLE(9009, "Trợ lý chưa thể lưu dữ liệu, vui lòng thử lại", HttpStatus.SERVICE_UNAVAILABLE),
    TOOL_LIMIT(9010, "Đã đạt giới hạn gọi công cụ trong lượt này", HttpStatus.TOO_MANY_REQUESTS),
    AI_TIMEOUT(9011, "Trợ lý mất quá nhiều thời gian để phản hồi, vui lòng thử lại", HttpStatus.GATEWAY_TIMEOUT),
    AI_BUSY(9012, "Trợ lý đang bận, vui lòng thử lại sau", HttpStatus.SERVICE_UNAVAILABLE),
    ROOM_CATEGORY_NOT_FOUND(9013, "Không tìm thấy hạng phòng đang kinh doanh với mã đã chọn", HttpStatus.NOT_FOUND),
    ROOM_TYPE_NOT_FOUND(9014, "Không tìm thấy loại phòng đang kinh doanh với mã đã chọn", HttpStatus.NOT_FOUND),
    TOOL_DATA_UNAVAILABLE(9015, "Chưa thể truy xuất dữ liệu HotelHub, vui lòng thử lại", HttpStatus.SERVICE_UNAVAILABLE),
    INVALID_TOOL_INPUT(9016, "Thông tin tra cứu không hợp lệ", HttpStatus.BAD_REQUEST),
    DRAFT_PRICE_CHANGED(9017, "Giá phòng đã thay đổi. Vui lòng kiểm tra giá mới và xác nhận lại.", HttpStatus.CONFLICT),
    DRAFT_SELECTION_CHANGED(9018, "Lựa chọn hiện tại khác bản nháp. Vui lòng tạo bản nháp mới.", HttpStatus.CONFLICT),
    INVALID_IDEMPOTENCY_KEY(9019, "Idempotency-Key phải là UUID hợp lệ", HttpStatus.BAD_REQUEST),
    AI_DAILY_QUOTA(9020, "Trợ lý AI đã hết lượt trong ngày. Bạn vẫn có thể nhập “Xem hạng phòng” hoặc tìm phòng trên trang đặt phòng.", HttpStatus.SERVICE_UNAVAILABLE);

    private final int code;
    private final String message;
    private final HttpStatus httpStatus;

    AssistantErrorCode(int code, String message, HttpStatus httpStatus) {
        this.code = code; this.message = message; this.httpStatus = httpStatus;
    }

    public int getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }

    public HttpStatus getHttpStatus() {
        return httpStatus;
    }
}
