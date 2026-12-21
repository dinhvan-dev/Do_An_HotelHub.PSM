package com.hotelhub.assistant.dto.response;

import com.hotelhub.assistant.domain.BedPreference;
import com.hotelhub.assistant.domain.ChatMissingField;
import com.hotelhub.property.domain.RoomViewType;
import lombok.Value;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Value
public class RoomSearchUpdate {
    LocalDate checkInDate;
    LocalDate checkOutDate;
    Integer adults;
    Integer children;
    BigDecimal maxPricePerNight;
    String roomCategoryId;
    RoomViewType viewType;
    String selectedRoomTypeId;
    List<ChatMissingField> clearFields;
    boolean reset;
    boolean clearBudget;
    boolean clearCategory;
    boolean clearView;
    boolean clearSelection;
    BedPreference bed;
    boolean clearBed;
}
