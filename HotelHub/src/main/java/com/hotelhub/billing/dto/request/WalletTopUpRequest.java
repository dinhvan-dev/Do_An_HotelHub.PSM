package com.hotelhub.billing.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WalletTopUpRequest {

    @NotNull(message = "Số tiền nạp ví không được để trống")
    @DecimalMin(value = "10000", message = "Số tiền nạp ví tối thiểu là 10,000 VNĐ")
    @DecimalMax(value = "50000000", message = "Số tiền nạp ví tối đa mỗi lần là 50,000,000 VNĐ")
    private BigDecimal amount;

    private String bankCode;
}
