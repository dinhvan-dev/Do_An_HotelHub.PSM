package com.hotelhub.booking.dto.request;

import com.hotelhub.booking.domain.BookingStatus;
import lombok.*;

import java.time.LocalDate;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookingSearchCriteria {

    private String keyword;
    private BookingStatus status;
    private LocalDate checkInDateFrom;
    private LocalDate checkInDateTo;
}