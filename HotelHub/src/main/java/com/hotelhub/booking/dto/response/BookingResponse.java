package com.hotelhub.booking.dto.response;

import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.domain.FloorPreference;
import com.hotelhub.booking.domain.SourceType;
import com.hotelhub.property.domain.RoomViewType;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookingResponse {

    private String bookingId;
    private String id;
    private String bookingCode;
    private String guestId;
    private String guestName;
    private String guestPhone;
    private String roomTypeName;
    private String roomNumber;
    private LocalDate checkInDate;
    private LocalDate checkOutDate;
    private Integer totalNights;
    private BookingStatus status;
    private SourceType sourceType;
    private FloorPreference floorPreference;
    private RoomViewType viewPreference;
    private boolean preferAdjacentRooms;
    private boolean preferQuietRoom;
    private Integer totalRooms;
    private BigDecimal totalAmount;
    private BigDecimal depositAmount;
    private BigDecimal paidAmount;
    private Instant createdAt;
    private Instant updatedAt;
}