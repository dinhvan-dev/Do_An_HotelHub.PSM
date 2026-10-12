package com.hotelhub.billing.dto.request;

import com.hotelhub.billing.enums.ChargeType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class AddChargeRequest {

    @NotBlank(message = " mã booking không được để trống")
    private String bookingCode;

    @NotBlank(message = " mô tả không được để trống")
    private String description;

    @DecimalMin(value = "0.00", message = " giá đơn vị không được nhỏ hơn 0")
    private BigDecimal unitPrice = BigDecimal.ZERO;

    @NotNull(message = " loại phụ thu không được để trống")
    private ChargeType chargeType;

    @Min(value = 1, message = " số lượng không được nhỏ hơn 1")
    private Integer quantity;
}
