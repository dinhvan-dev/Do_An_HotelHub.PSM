package com.hotelhub.billing.dto.response;

import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ShiftReportResponse {
    private String staffUsername;           // Tên nhân viên thu ngân (hoặc "ALL" nếu xem toàn khách sạn)
    private Instant fromTime;               // Thời gian bắt đầu ca
    private Instant toTime;                 // Thời gian kết thúc ca
    private BigDecimal totalCashCollected;  // Tổng tiền mặt thu vào
    private BigDecimal totalBankTransferCollected;
    private BigDecimal totalVnPayCollected; // Tổng tiền online VNPAY thu vào
    private BigDecimal totalWalletCollected;// Tổng tiền thu qua Ví HotelHub
    private BigDecimal totalRefunded;       // Tổng tiền đã hoàn
    private BigDecimal netCashInHand;       // Tiền mặt thực tế trong két phải bàn giao
    private int transactionCount;           // Tổng số giao dịch trong ca
    private List<PaymentResponse> transactions; // Chi tiết từng giao dịch
}
