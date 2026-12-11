package com.hotelhub.booking.dto.request;

import com.hotelhub.booking.domain.FloorPreference;
import com.hotelhub.booking.domain.SourceType;
import com.hotelhub.property.domain.RoomViewType;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookingCreateRequest {

    @NotBlank(message = "ID khách hàng không được để trống")
    private String guestId;

    @NotNull(message = "Ngày nhận phòng không được để trống")
    @FutureOrPresent(message = "Ngày nhận phòng phải từ ngày hiện tại trở đi")
    private LocalDate checkInDate;

    @NotNull(message = "Ngày trả phòng không được để trống")
    @Future(message = "Ngày trả phòng phải ở tương lai")
    private LocalDate checkOutDate;

    private LocalTime expectedCheckInTime;
    private LocalTime expectedCheckOutTime;

    @NotNull(message = "Nguồn đặt phòng không được để trống")
    @Builder.Default
    private SourceType sourceType = SourceType.DIRECT;

    @NotEmpty(message = "Đơn đặt phòng phải có ít nhất một phòng")
    private List<@Valid BookingItemRequest> items;

    @DecimalMin(value = "0.0", message = "Số tiền đặt cọc không được âm")
    @Digits(integer = 12, fraction = 2, message = "Số tiền đặt cọc không hợp lệ")
    @Builder.Default
    private BigDecimal depositAmount = BigDecimal.ZERO;

    @Builder.Default
    private FloorPreference floorPreference = FloorPreference.ANY;

    private RoomViewType viewPreference;

    @Builder.Default
    private boolean preferAdjacentRooms = false;

    @Builder.Default
    private boolean preferQuietRoom = false;

    @Builder.Default
    private boolean waitForOnlinePayment = false;

    @Size(max = 500, message = "Yêu cầu đặc biệt không vượt quá 500 ký tự")
    private String specialRequests;

    @JsonIgnore
    @AssertTrue(message = "Ngày trả phòng phải sau ngày nhận phòng ít nhất 1 đêm")
    public boolean isDateRangeValid() {
        return checkInDate != null && checkOutDate != null && checkOutDate.isAfter(checkInDate);
    }
}
