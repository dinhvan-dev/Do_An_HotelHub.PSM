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
public class DepositPaymentRequest {
    @NotBlank(message = "Mã đơn đặt phòng không được để trống")
    private String bookingCode;

    @NotNull(message = "Số tiền cọc không được để trống")
    @DecimalMin(value = "1000.0", message = "Số tiền cọc tối thiểu là 1,000 VNĐ")
    private BigDecimal amount;

    @NotNull(message = "Phương thức thanh toán không được để trống")
    private PaymentMethod paymentMethod; // BANK_TRANSFER, CREDIT_CARD, CASH...

    private String transactionRef; // Mã giao dịch ngân hàng / cổng thanh toán (nếu có)

    private String note;
}
