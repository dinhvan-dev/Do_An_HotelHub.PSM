package com.hotelhub.assistant.dto.request;

import com.hotelhub.booking.dto.request.GuestBookingCreateRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
public class BookingDraftConfirmRequest {
    @NotNull @Valid
    private GuestBookingCreateRequest booking;

    @NotNull @PositiveOrZero @Digits(integer = 12, fraction = 2)
    private BigDecimal expectedTotal;

    @AssertTrue
    private boolean confirmed;
}
