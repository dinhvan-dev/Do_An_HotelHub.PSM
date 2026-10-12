package com.hotelhub.booking.event;

import lombok.*;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookingCheckedOutEvent implements Serializable {

    private static final long serialVersionUID = 1L;

    @Builder.Default
    private String eventId = UUID.randomUUID().toString();

    @Builder.Default
    private Instant occurredAt = Instant.now();

    private String bookingId;
    private String bookingCode;
    private String guestId;
    private Integer totalNights;
    private BigDecimal finalTotalAmount;
    private List<String> vacatedRoomIds;
}