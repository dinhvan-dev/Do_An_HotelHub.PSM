package com.hotelhub.booking.dto.response;

import com.hotelhub.booking.domain.BookingStatus;
import com.hotelhub.booking.domain.SourceType;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookingDetailResponse {

    private UUID id;
    private String bookingCode;
    private UUID guestId;
    private String guestName;
    private String guestPhone;
    private String guestEmail;
    private LocalDate checkInDate;
    private LocalDate checkOutDate;
    private Integer totalNights;
    private BookingStatus status;
    private SourceType sourceType;
    private BigDecimal totalAmount;
    private BigDecimal depositAmount;
    private String specialRequests;
    private String cancelReason;
    private Instant cancelledAt;
    private List<BookingItemResponse> items;
    private Instant createdAt;
    private Instant updatedAt;
}