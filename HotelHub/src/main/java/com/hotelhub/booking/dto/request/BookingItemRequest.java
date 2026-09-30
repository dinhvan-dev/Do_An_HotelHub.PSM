package com.hotelhub.booking.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookingItemRequest {

    @NotNull(message = "ID hạng phòng không được để trống")
    private UUID roomTypeId;

    @NotNull(message = "Số lượng người lớn không được để trống")
    @Min(value = 1, message = "Mỗi phòng phải có ít nhất 1 người lớn")
    @Max(value = 10, message = "Số lượng người lớn vượt quá quy định")
    @Builder.Default
    private Integer adults = 1;

    @Min(value = 0, message = "Số lượng trẻ em không được âm")
    @Max(value = 6, message = "Số lượng trẻ em vượt quá quy định")
    @Builder.Default
    private Integer children = 0;
}