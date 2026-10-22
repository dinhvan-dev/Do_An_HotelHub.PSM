package com.hotelhub.booking.dto.request;

import jakarta.validation.constraints.Size;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NoShowRequest {

    @Size(max = 500, message = "Ghi chú không vượt quá 500 ký tự")
    private String note; // VD: "Quá 22h00 không đến nhận phòng, gọi 3 cuộc không nhấc máy"
}