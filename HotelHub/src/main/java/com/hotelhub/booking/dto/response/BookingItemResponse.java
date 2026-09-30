package com.hotelhub.booking.dto.response;

import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookingItemResponse {

    private UUID id;            // bookingItemId
    private UUID roomTypeId;
    private String roomTypeName;
    private UUID roomId;        // null nếu chưa check-in
    private String roomNumber;  // null nếu chưa check-in
    private BigDecimal nightlyRate;
    private BigDecimal subtotal;
    private Integer adults;
    private Integer children;
}