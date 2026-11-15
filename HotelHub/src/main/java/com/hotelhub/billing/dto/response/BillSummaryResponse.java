package com.hotelhub.billing.dto.response;

import com.hotelhub.billing.enums.PaymentStatus;
import com.hotelhub.booking.domain.BookingStatus;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class BillSummaryResponse {
    // 1. Thông tin Đơn & Trạng thái
    private String bookingCode;
    private BookingStatus bookingStatus;
    // 2. Thông tin Khách hàng (MỚI)
    private String guestName;
    private String guestPhone;
    private String guestEmail;
    // 3. Thông tin Phòng & Lưu trú (MỚI)
    private String roomNumber;       // VD: "301" hoặc "301, 302" hoặc "Chưa nhận phòng"
    private String roomTypeName;     // VD: "Deluxe King"
    private LocalDate checkInDate;
    private LocalDate checkOutDate;
    private Integer totalNights;
    // 4. Bảng kê Tài chính
    private List<ChargeResponse> charges;
    private List<PaymentResponse> payments;
    private BigDecimal totalCharges;
    private BigDecimal totalRefunds;
    private BigDecimal totalPaid;
    private BigDecimal balance;
    private boolean settled;        // Đã thanh toán hết chưa? (true nếu balance <= 0)

}
