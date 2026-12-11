package com.hotelhub.booking.dto.response;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.domain.FloorPreference;
import com.hotelhub.booking.domain.SourceType;
import com.hotelhub.property.domain.RoomViewType;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookingDetailResponse {

    private String bookingId;
    private String id;
    private String bookingCode;
    private String guestId;
    private String guestName;
    private String guestPhone;
    private String guestEmail;
    private String roomTypeName;
    private String roomNumber;
    private LocalDate checkInDate;
    private LocalDate checkOutDate;
    @JsonFormat(pattern = "HH:mm")
    private LocalTime expectedCheckInTime;
    @JsonFormat(pattern = "HH:mm")
    private LocalTime expectedCheckOutTime;
    private Integer totalNights;
    private BookingStatus status;
    private SourceType sourceType;
    private FloorPreference floorPreference;
    private RoomViewType viewPreference;
    private boolean preferAdjacentRooms;
    private boolean preferQuietRoom;
    private BigDecimal totalAmount;
    private BigDecimal depositAmount;
    private BigDecimal paidAmount;
    private BigDecimal refundedToWalletAmount;
    private String specialRequests;
    private String cancelReason;
    private Instant cancelledAt;
    private List<BookingItemResponse> items;
    private Instant createdAt;
    private Instant updatedAt;
}
