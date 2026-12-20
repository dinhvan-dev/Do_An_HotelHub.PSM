package com.hotelhub.booking.dto.request;

import com.hotelhub.billing.enums.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.math.BigDecimal;
import java.util.Map;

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

    // Mỗi phòng chưa ghi phí có một danh sách món. Danh sách rỗng nghĩa là khách không dùng.
    private Map<String, Map<String, Integer>> minibarByRoom;

    public boolean supportsReceptionPayment() {
        return settlement == null || settlement.method() == PaymentMethod.CASH
                || settlement.method() == PaymentMethod.BANK_TRANSFER;
    }

    public record Settlement(
            @NotNull PaymentMethod method,
            @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount,
            Boolean transferConfirmed
    ) {
        @AssertTrue(message = "Vui lòng xác nhận tài khoản khách sạn đã nhận đủ tiền chuyển khoản.")
        public boolean isTransferVerified() {
            return method != PaymentMethod.BANK_TRANSFER || Boolean.TRUE.equals(transferConfirmed);
        }
    }
}
