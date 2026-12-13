package com.hotelhub.booking.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookingCancelRequest {

    @NotBlank(message = "Lý do hủy đơn đặt phòng là bắt buộc")
    @Size(max = 500, message = "Lý do hủy không vượt quá 500 ký tự")
    private String reason;
    private java.math.BigDecimal expectedRefund;
}