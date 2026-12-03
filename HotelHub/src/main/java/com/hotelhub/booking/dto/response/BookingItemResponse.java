package com.hotelhub.booking.dto.response;

import com.hotelhub.property.domain.RoomViewType;
import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookingItemResponse {

    private String bookingItemId;
    private String id;            // bookingItemId alias
    private String roomTypeId;
    private String roomTypeName;
    private String roomCategoryName;
    private String bedConfiguration;
    private String roomId;        // phòng vật lý khách đã chọn trước hoặc được gán khi check-in
    private String roomNumber;    // số phòng vật lý (VD: 104)
    private Integer roomFloor;    // tầng của phòng vật lý
    private RoomViewType roomViewType; // hướng nhìn thực tế của phòng vật lý
    private BigDecimal nightlyRate;
    private BigDecimal subtotal;
    private Integer adults;
    private Integer children;
}