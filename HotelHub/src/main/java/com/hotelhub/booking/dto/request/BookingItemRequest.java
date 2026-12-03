package com.hotelhub.booking.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookingItemRequest {

    @NotBlank(message = "ID hạng phòng không được để trống")
    private String roomTypeId;

    /**
     * Tùy chọn: ID phòng vật lý cụ thể (VD: Phòng 104) khi khách chọn trực tiếp số phòng lúc đặt.
     * Nếu chỉ định roomId, quantity phải bằng 1.
     */
    private String roomId;

    @NotNull(message = "Số lượng người lớn không được để trống")
    @Min(value = 1, message = "Mỗi phòng phải có ít nhất 1 người lớn")
    @Max(value = 10, message = "Số lượng người lớn vượt quá quy định")
    @Builder.Default
    private Integer adults = 1;

    @Min(value = 0, message = "Số lượng trẻ em không được âm")
    @Max(value = 6, message = "Số lượng trẻ em vượt quá quy định")
    @Builder.Default
    private Integer children = 0;

    @Min(value = 1, message = "Số lượng phòng tối thiểu là 1")
    @Max(value = 20, message = "Số lượng phòng tối đa cho mỗi loại là 20")
    @Builder.Default
    private Integer quantity = 1;
}