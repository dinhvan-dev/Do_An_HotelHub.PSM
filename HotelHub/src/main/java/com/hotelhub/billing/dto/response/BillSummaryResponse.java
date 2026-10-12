package com.hotelhub.billing.dto.response;

import lombok.*;

import java.math.BigDecimal;
import java.util.List;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class BillSummaryResponse {
    private String bookingCode;
    private String guestName;
    private String roomNumber;
    private String roomTypeName;
    private List<ChargeResponse> charges; // Chứa tiền phòng, minibar, giặt là...
    private List<PaymentResponse> payments; // Chứa tiền cọc, tiền trả thêm...
    private BigDecimal totalCharges; // Tổng tiền các khoản phí cộng lại
    private BigDecimal totalPaid;    // Tổng tiền khách đã trả cộng lại
    private BigDecimal balance;      // Số dư còn thiếu = totalCharges - totalPaid
    private boolean settled;         // Đã thanh toán hết chưa? (true nếu balance <= 0)

}
