package com.hotelhub.booking.dto.response;

import com.hotelhub.property.domain.RoomViewType;
import lombok.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RoomAvailabilityResponse {

    private String roomTypeId;
    private String roomTypeName;
    private String roomTypeCode;
    private String roomCategoryId;
    private String roomCategoryCode;
    private String roomCategoryName;
    private Integer tierLevel;
    private String bedConfiguration;
    private RoomViewType viewType;
    private BigDecimal basePrice;
    private Integer maxOccupancy;
    private Integer extraAdultsAllowed;
    private Integer extraChildrenAllowed;
    private Double sizeM2;
    private String coverImageUrl;
    private List<String> galleryImages;
    private String description;
    private Set<String> amenities;
    private Integer totalRoomsCount;
    private Integer availableRoomsCount;
}