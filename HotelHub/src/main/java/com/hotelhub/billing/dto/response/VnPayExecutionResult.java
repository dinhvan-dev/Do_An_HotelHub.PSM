package com.hotelhub.billing.dto.response;

import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
/**
 * Kết quả thực thi giao dịch VNPay nội bộ (Single Source of Truth).
 */
public class VnPayExecutionResult {
    private boolean success;
    private String responseCode;      // Mã VNPay: "00", "01", "02", "04", "97", "99"...
    private String message;           // Thông báo hiển thị cho người dùng
    private String bookingCode;
    private String transactionNo;
    private BigDecimal amount;
    private String bankCode;
    private boolean roomSoldOut;
    private boolean walletTopUp;

    public VnPayExecutionResult(
            boolean success,
            String responseCode,
            String message,
            String bookingCode,
            String transactionNo,
            BigDecimal amount,
            String bankCode,
            boolean roomSoldOut
    ) {
        this(success, responseCode, message, bookingCode, transactionNo, amount, bankCode, roomSoldOut, false);
    }
}