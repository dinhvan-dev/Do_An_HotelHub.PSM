package com.hotelhub.billing.dto.request;
import com.hotelhub.billing.enums.PaymentType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VnPayPaymentUrlRequest {
    @NotBlank(message = "Mã đơn đặt phòng không được để trống")
    private String bookingCode;

    @NotNull(message = "Loại thanh toán không được để trống (DEPOSIT hoặc FULL_PAYMENT)")
    private PaymentType paymentType; // DEPOSIT hoặc FULL_PAYMENT

    private boolean checkout;

    private String bankCode; // Tùy chọn: VNBANK, VNPAYQR, INTCARD (để trống nếu muốn khách tự chọn trên VNPAY)
}
