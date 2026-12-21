package com.hotelhub.assistant.domain;

import com.hotelhub.assistant.dto.request.RoomSearchRequest;
import com.hotelhub.property.domain.RoomViewType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

public record RoomSearchMemory(LocalDate checkInDate, LocalDate checkOutDate, Integer adults, Integer children,
                               BigDecimal maxPricePerNight, String roomCategoryId, RoomViewType viewType,
                               String selectedRoomTypeId, BedPreference bed) {
    public RoomSearchMemory(LocalDate checkInDate, LocalDate checkOutDate, Integer adults, Integer children,
                            BigDecimal maxPricePerNight, String roomCategoryId, RoomViewType viewType,
                            String selectedRoomTypeId) {
        this(checkInDate, checkOutDate, adults, children, maxPricePerNight, roomCategoryId, viewType, selectedRoomTypeId, null);
    }

    public static final int MAX_STAY_NIGHTS = 30;
    public static final RoomSearchMemory EMPTY = new RoomSearchMemory(null, null, null, null, null, null, null, null);

    public RoomSearchMemory {
        if (maxPricePerNight != null) maxPricePerNight = maxPricePerNight.stripTrailingZeros();
    }

    public static RoomSearchMemory from(RoomSearchRequest request, String selection) {
        return new RoomSearchMemory(request.getCheckInDate(), request.getCheckOutDate(), request.getAdults(),
                request.getChildren(), request.getMaxPricePerNight(), request.getRoomCategoryId(),
                request.getViewType(), selection, request.getBed());
    }

    public RoomSearchRequest toRequest() {
        return new RoomSearchRequest(checkInDate, checkOutDate, adults, children, maxPricePerNight, roomCategoryId, viewType, bed);
    }

    public RoomSearchMemory withoutExpiredDates(LocalDate today) {
        LocalDate validCheckIn = checkInDate != null && !checkInDate.isBefore(today) ? checkInDate : null;
        boolean invalidCheckOut = checkOutDate != null && (!checkOutDate.isAfter(today) || (validCheckIn != null
                && (!checkOutDate.isAfter(validCheckIn) || ChronoUnit.DAYS.between(validCheckIn, checkOutDate) > MAX_STAY_NIGHTS)));
        return new RoomSearchMemory(validCheckIn, invalidCheckOut ? null : checkOutDate,
                adults, children, maxPricePerNight, roomCategoryId, viewType, selectedRoomTypeId, bed);
    }

    public List<ChatMissingField> missingFields() {
        var fields = new ArrayList<ChatMissingField>();
        if (checkInDate == null) fields.add(ChatMissingField.CHECK_IN_DATE);
        if (checkOutDate == null) fields.add(ChatMissingField.CHECK_OUT_DATE);
        if (adults == null) fields.add(ChatMissingField.ADULTS);
        if (children == null) fields.add(ChatMissingField.CHILDREN);
        return List.copyOf(fields);
    }
}
