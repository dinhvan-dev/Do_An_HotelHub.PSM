package com.hotelhub.booking.dto.request;

import com.hotelhub.billing.enums.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CheckOutRequest {

    @DecimalMin(value = "0.0", message = "Phụ phí phát sinh không được âm")
    @Digits(integer = 12, fraction = 2, message = "Phụ phí không hợp lệ")
    @Builder.Default
    private BigDecimal damageSurcharge = BigDecimal.ZERO;

    @Size(max = 500, message = "Ghi chú trả phòng không vượt quá 500 ký tự")
    private String note;

    @Valid
    private Settlement settlement;

    public record Settlement(
            @NotNull PaymentMethod method,
            @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount
    ) {}
}
