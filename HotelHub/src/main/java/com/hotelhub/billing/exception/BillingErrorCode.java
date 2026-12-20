package com.hotelhub.billing.exception;

import com.hotelhub.common.exception.ErrorCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Mã lỗi riêng cho module Billing & Payment (Quản lý chi phí & thanh toán: 5000 - 5099).
 */
@Getter
public enum BillingErrorCode implements ErrorCode {

    BOOKING_NOT_FOUND(5001, "Không tìm thấy đơn đặt phòng", HttpStatus.NOT_FOUND),
    CHARGE_NOT_FOUND(5002, "Không tìm thấy khoản phụ phí", HttpStatus.NOT_FOUND),
    CANNOT_ADD_CHARGE_TO_COMPLETED_BOOKING(5003, "Không thể thêm phụ phí vào đơn đã trả phòng hoặc đã hủy", HttpStatus.BAD_REQUEST),
    CANNOT_DELETE_ROOM_CHARGE(5004, "Không được phép xóa khoản phí tiền phòng gốc", HttpStatus.BAD_REQUEST),
    PAYMENT_AMOUNT_INVALID(5005, "Số tiền thanh toán phải lớn hơn 0", HttpStatus.BAD_REQUEST),
    PAYMENT_CODE_ALREADY_EXISTS(5006, "Mã giao dịch thanh toán đã tồn tại trong hệ thống", HttpStatus.CONFLICT),
    BILL_ALREADY_SETTLED(5007, "Hóa đơn đã được tất toán xong, không còn số dư cần thanh toán", HttpStatus.BAD_REQUEST),
    CANNOT_ADD_CHARGE_TO_SETTLED_BOOKING(5008, "Hóa đơn đã được thanh toán hoàn tất. Tất cả phụ phí phải được ghi nhận trước khi thanh toán", HttpStatus.BAD_REQUEST),
    INVALID_CHARGE_AMOUNT(5009,"Đơn đặt phòng không ở trạng thái chờ thanh toán!", HttpStatus.BAD_REQUEST),
    INVALID_PAYMENT_METHOD(5010,"Loại thanh toán không được hỗ trợ qua VNPAY!", HttpStatus.UNAUTHORIZED),
    PAYMENT_AMOUNT_EXCEEDS_BALANCE(5011, "Số tiền thanh toán vượt quá số dư nợ còn lại của hóa đơn", HttpStatus.BAD_REQUEST),
    VNPAY_CONFIG_MISSING(5012, "Cổng thanh toán VNPAY chưa được cấu hình đầy đủ (thiếu VNPAY_TMN_CODE hoặc VNPAY_HASH_SECRET)", HttpStatus.SERVICE_UNAVAILABLE),
    INSUFFICIENT_WALLET_BALANCE(5013, "Số dư Ví HotelHub không đủ để thực hiện giao dịch này", HttpStatus.BAD_REQUEST),
    WALLET_LOCK_FAILED(5014, "Ví HotelHub đang xử lý một giao dịch khác, vui lòng thử lại sau giây lát", HttpStatus.CONFLICT),
    WALLET_TOPUP_NOT_FOUND(5015, "Không tìm thấy giao dịch nạp ví tương ứng", HttpStatus.NOT_FOUND),
    SETTLEMENT_PENDING(5016, "Đang chờ kết quả tất toán VNPAY. Vui lòng đợi xác nhận hoặc phiên hết hạn trước khi thu tiếp", HttpStatus.CONFLICT),
    CHECKOUT_REQUIRED(5017, "Chỉ được tất toán khi làm thủ tục trả phòng cho khách đã nhận phòng.", HttpStatus.CONFLICT);

    private final int code;
    private final String message;
    private final HttpStatus httpStatus;

    BillingErrorCode(int code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }
}
