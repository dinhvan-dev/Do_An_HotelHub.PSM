package com.hotelhub.billing.util;

import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalTime;

@Component
public class SurchargeCalculator {

    private static final long GRACE_PERIOD_MINUTES = 30; // 30 phút ân hạn

    /**
     * Tính phí trả phòng trễ (Late Checkout)
     */
    public BigDecimal calculateLateCheckoutFee(LocalTime scheduledCheckout, LocalTime actualCheckout, BigDecimal hourlyFee) {
        if (scheduledCheckout == null || actualCheckout == null || hourlyFee == null) {
            return BigDecimal.ZERO;
        }

        // Checkout đúng giờ hoặc sớm hơn -> Miễn phí
        if (!actualCheckout.isAfter(scheduledCheckout)) {
            return BigDecimal.ZERO;
        }

        long delayMinutes = Duration.between(scheduledCheckout, actualCheckout).toMinutes();

        // 1. Trong thời gian ân hạn <= 30 phút -> Miễn phí
        if (delayMinutes <= GRACE_PERIOD_MINUTES) {
            return BigDecimal.ZERO;
        }

        // 2. Vượt quá 30 phút -> Làm tròn lên theo giờ (VD: 35 phút tính 1 giờ)
        long billableHours = (long) Math.ceil((double) delayMinutes / 60.0);
        return hourlyFee.multiply(BigDecimal.valueOf(billableHours));
    }
}