package com.hotelhub.booking.dto.response;

import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RoomAvailabilityResponse {

    private UUID roomTypeId;
    private String roomTypeName;
    private String roomTypeCode;
    private BigDecimal basePrice;
    private Integer maxOccupancy;
    private Integer availableRoomsCount;
}