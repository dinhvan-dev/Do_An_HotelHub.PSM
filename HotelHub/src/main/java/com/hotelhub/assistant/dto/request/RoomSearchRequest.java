package com.hotelhub.assistant.dto.request;

import com.hotelhub.assistant.domain.BedPreference;
import com.hotelhub.property.domain.RoomViewType;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class RoomSearchRequest {
    private LocalDate checkInDate;
    private LocalDate checkOutDate;
    private Integer adults;
    private Integer children;
    private BigDecimal maxPricePerNight;
    private String roomCategoryId;
    private RoomViewType viewType;
    private BedPreference bed;

    public RoomSearchRequest(LocalDate checkInDate, LocalDate checkOutDate, Integer adults, Integer children,
                             BigDecimal maxPricePerNight, String roomCategoryId, RoomViewType viewType) {
        this(checkInDate, checkOutDate, adults, children, maxPricePerNight, roomCategoryId, viewType, null);
    }
}
