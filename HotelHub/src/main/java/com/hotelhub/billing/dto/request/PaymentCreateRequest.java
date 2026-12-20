package com.hotelhub.billing.dto.request;

import com.hotelhub.billing.enums.PaymentMethod;
import com.hotelhub.billing.enums.PaymentType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class PaymentCreateRequest {

    @NotBlank(message = " mã booking không được để trống")
    private String bookingCode;

    @NotNull(message = " phương thức thanh toán không được để trống")
    private PaymentMethod paymentMethod;

    @NotNull(message = "Số tiền thanh toán không được để trống")
    @DecimalMin(value = "0.00", message = " số tiền thanh toán không được nhỏ hơn 0")
    private BigDecimal amount = BigDecimal.ZERO;

    @NotNull(message = " loại thanh toán không được để trống")
    private PaymentType paymentType;

    private String note;

    // API thu ngân độc lập không có bước đối chiếu chuyển khoản của quy trình trả phòng.
    @AssertTrue(message = "Vui lòng xác nhận chuyển khoản trong màn hình trả phòng.")
    public boolean isCounterMethodAllowed() {
        return paymentMethod != PaymentMethod.BANK_TRANSFER;
    }
}
