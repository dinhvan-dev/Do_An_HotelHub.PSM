package com.hotelhub.booking.dto.response;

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
    private String roomId;        // null nếu chưa check-in
    private String roomNumber;  // null nếu chưa check-in
    private BigDecimal nightlyRate;
    private BigDecimal subtotal;
    private Integer adults;
    private Integer children;
}