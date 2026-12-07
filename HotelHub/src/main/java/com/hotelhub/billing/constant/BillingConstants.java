package com.hotelhub.billing.constant;

import java.math.BigDecimal;

public final class BillingConstants {

    private BillingConstants() {
        // Ngăn việc khởi tạo instance
    }

    // --- 1. TIỀN TỐ MÃ GIAO DỊCH (PAYMENT CODE PREFIXES) ---
    public static final String PREFIX_PAYMENT = "PAY-";
    public static final String PREFIX_DEPOSIT = "DEP-";
    public static final String PREFIX_REFUND = "REF-";
    public static final String PREFIX_AUTO_REFUND = "REF-AUTO-";
    public static final String PREFIX_VNPAY = "VNP-";
    public static final String PREFIX_VNPAY_FAILED = "VNP-FAIL-";
    public static final String PREFIX_WALLET = "WAL-";
    public static final String PREFIX_WALLET_TOPUP = "WTOP-";
    public static final String PREFIX_WALLET_REFUND = "WREF-";

    // --- 2. THAM SỐ NGHIỆP VỤ & TÀI CHÍNH ---
    public static final BigDecimal DEFAULT_DEPOSIT_RATE = BigDecimal.valueOf(0.3); // Tỷ lệ cọc 30%
    public static final BigDecimal MIN_VNPAY_AMOUNT = BigDecimal.valueOf(5000);    // Tối thiểu 5,000 VNĐ
    public static final BigDecimal MIN_WALLET_TOPUP_AMOUNT = BigDecimal.valueOf(10000);     // Nạp ví tối thiểu 10,000 VNĐ
    public static final BigDecimal MAX_WALLET_TOPUP_AMOUNT = BigDecimal.valueOf(50000000);  // Nạp ví tối đa 50,000,000 VNĐ/lần
    public static final int PAYMENT_TIMEOUT_MINUTES = 5;                           // Hạn thanh toán 5 phút

    // --- 3. MÃ PHẢN HỒI CHUẨN CỦA VNPAY ---
    public static final String VNP_CODE_SUCCESS = "00";
    public static final String VNPAY_CHECKOUT_REFERENCE_SUFFIX = "CO";
    public static final String VNP_CODE_ORDER_NOT_FOUND = "01";
    public static final String VNP_CODE_ALREADY_CONFIRMED = "02";
    public static final String VNP_CODE_INVALID_AMOUNT = "04";
    public static final String VNP_CODE_INVALID_SIGNATURE = "97";
    public static final String VNP_CODE_UNKNOWN_ERROR = "99";
}
