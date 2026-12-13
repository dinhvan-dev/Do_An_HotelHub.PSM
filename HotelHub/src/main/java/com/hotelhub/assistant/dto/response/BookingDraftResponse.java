package com.hotelhub.assistant.dto.response;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class BookingDraftResponse {
    private String draftId;
    private String roomTypeId;
    private String roomTypeName;
    private LocalDate checkInDate;
    private LocalDate checkOutDate;
    private int adults;
    private int children;
    private int quantity;
    private BigDecimal basePricePerNight;
    private BigDecimal estimatedBaseTotal;
    private Instant expiresAt;
    private String notice;
    private BigDecimal estimatedDeposit;
    private String bookingId;
}
