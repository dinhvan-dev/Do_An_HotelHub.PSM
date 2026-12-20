package com.hotelhub.billing.dto.request;
import com.hotelhub.billing.enums.PaymentType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import java.util.Map;
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VnPayPaymentUrlRequest {
    @NotBlank(message = "Mã đơn đặt phòng không được để trống")
    private String bookingCode;

    @NotNull(message = "Loại thanh toán không được để trống")
    private PaymentType paymentType;

    private boolean checkout;
    private Map<String, Map<String, Integer>> minibarByRoom;

    private String bankCode; // Tùy chọn: VNBANK, VNPAYQR, INTCARD (để trống nếu muốn khách tự chọn trên VNPAY)
}
