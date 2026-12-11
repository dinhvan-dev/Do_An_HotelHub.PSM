package com.hotelhub.booking.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.hotelhub.billing.enums.PaymentMethod;
import com.hotelhub.booking.domain.FloorPreference;
import com.hotelhub.guest.domain.IdType;
import com.hotelhub.property.domain.RoomViewType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GuestBookingCreateRequest {

    @NotNull(message = "Ngày nhận phòng không được để trống")
    @FutureOrPresent(message = "Ngày nhận phòng phải từ ngày hiện tại trở đi")
    private LocalDate checkInDate;

    @NotNull(message = "Ngày trả phòng không được để trống")
    @Future(message = "Ngày trả phòng phải ở tương lai")
    private LocalDate checkOutDate;

    private LocalTime expectedCheckInTime;
    private LocalTime expectedCheckOutTime;

    @NotEmpty(message = "Đơn đặt phòng phải có ít nhất một phòng")
    private List<@Valid BookingItemRequest> items;

    @NotBlank(message = "Họ và tên khách lưu trú không được để trống")
    @Size(max = 100, message = "Họ và tên không vượt quá 100 ký tự")
    private String fullName;

    @NotBlank(message = "Số điện thoại liên hệ không được để trống")
    @Size(max = 20, message = "Số điện thoại không vượt quá 20 ký tự")
    private String phoneNumber;

    @Email(message = "Địa chỉ email không đúng định dạng")
    @Size(max = 100, message = "Email không vượt quá 100 ký tự")
    private String email;

    @Builder.Default
    private IdType idType = IdType.CITIZEN_ID;

    @Size(max = 50, message = "Số giấy tờ tùy thân không vượt quá 50 ký tự")
    private String idNumber;

    @Builder.Default
    private FloorPreference floorPreference = FloorPreference.ANY;

    private RoomViewType viewPreference;

    @Builder.Default
    private boolean preferAdjacentRooms = false;

    @Builder.Default
    private boolean preferQuietRoom = false;

    @Size(max = 500, message = "Yêu cầu đặc biệt không vượt quá 500 ký tự")
    private String specialRequests;

    /**
     * true: đặt cọc online qua VNPAY (đơn khởi tạo PENDING giữ chỗ 5 phút)
     * false: thanh toán tại quầy khách sạn (đơn xác nhận giữ phòng trực tiếp)
     * (Giữ tương thích ngược nếu client chưa truyền paymentMethod tường minh)
     */
    @Builder.Default
    private boolean payDepositOnline = true;

    /**
     * Phương thức thanh toán khách chọn (3 cách):
     * - WALLET: Trừ trực tiếp số dư Ví HotelHub và chốt đơn CONFIRMED ngay
     * - VN_PAY: Khởi tạo đơn PENDING và chuyển cổng VNPAY
     * - CASH: Thanh toán tiền mặt tại khách sạn khi nhận phòng
     */
    private PaymentMethod paymentMethod;

    /**
     * Áp dụng khi thanh toán bằng Ví HotelHub:
     * - false (mặc định): chỉ trừ tiền cọc 30%
     * - true: thanh toán toàn bộ 100% tiền phòng bằng Ví ngay lúc đặt
     */
    @Builder.Default
    private boolean payFullAmount = false;

    @JsonIgnore
    @AssertTrue(message = "Ngày trả phòng phải sau ngày nhận phòng ít nhất 1 đêm")
    public boolean isDateRangeValid() {
        return checkInDate != null && checkOutDate != null && checkOutDate.isAfter(checkInDate);
    }
}
