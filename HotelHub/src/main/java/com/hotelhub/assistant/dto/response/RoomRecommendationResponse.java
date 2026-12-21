package com.hotelhub.assistant.dto.response;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class RoomRecommendationResponse {
    private String roomTypeId;
    private String name;
    private String category;
    private String viewType;
    private BigDecimal basePricePerNight;
    private Integer maxOccupancy;
    private Integer extraAdultsAllowed;
    private Integer extraChildrenAllowed;
    private Integer availableRoomsCount;
    private String coverImageUrl;
    private Set<String> amenities;
    private LocalDate checkInDate;
    private LocalDate checkOutDate;
    private int adults;
    private int children;
    private String bedConfiguration;
    private Double sizeM2;
}
