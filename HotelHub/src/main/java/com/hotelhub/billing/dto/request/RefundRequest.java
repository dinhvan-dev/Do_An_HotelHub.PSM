package com.hotelhub.billing.dto.request;

import com.hotelhub.billing.enums.PaymentMethod;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RefundRequest {
    @NotBlank(message = "Mã đơn không được để trống")
    private String bookingCode;

    @NotNull(message = "Số tiền hoàn không được để trống")
    @DecimalMin(value = "1000.0", message = "Số tiền hoàn tối thiểu là 1,000 VNĐ")
    private BigDecimal refundAmount;

    @NotNull(message = "Phương thức hoàn tiền không được để trống")
    private PaymentMethod paymentMethod; // BANK_TRANSFER, CASH...

    @NotBlank(message = "Lý do hoàn tiền không được để trống")
    private String reason; // VD: "Khách hủy phòng trước 3 ngày theo chính sách"
}
