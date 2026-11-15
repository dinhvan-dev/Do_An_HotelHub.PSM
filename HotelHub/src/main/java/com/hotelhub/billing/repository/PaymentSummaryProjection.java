package com.hotelhub.billing.repository;

import java.math.BigDecimal;

public interface PaymentSummaryProjection {
    BigDecimal getGrossPaid();     // Tổng tiền khách nạp vào (loại trừ hoàn)
    BigDecimal getTotalRefunded(); // Tổng tiền khách sạn đã hoàn cho khách
    BigDecimal getNetPaid();       // Thực thu ròng = Gross - Refunded
}
