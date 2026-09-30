package com.hotelhub.booking.dto.response;

import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.domain.SourceType;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookingResponse {

    private UUID id;
    private String bookingCode;
    private UUID guestId;
    private String guestName;
    private String guestPhone;
    private LocalDate checkInDate;
    private LocalDate checkOutDate;
    private Integer totalNights;
    private BookingStatus status;
    private SourceType sourceType;
    private Integer totalRooms;
    private BigDecimal totalAmount;
    private BigDecimal depositAmount;
    private Instant createdAt;
    private Instant updatedAt;
}