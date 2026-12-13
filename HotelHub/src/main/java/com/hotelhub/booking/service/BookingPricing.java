package com.hotelhub.booking.service;

import com.hotelhub.billing.constant.BillingConstants;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class BookingPricing {
    private BookingPricing() {}

    public static BigDecimal roomSubtotal(BigDecimal nightlyRate, long nights) {
        return nightlyRate.multiply(BigDecimal.valueOf(nights));
    }

    public static BigDecimal standardDeposit(BigDecimal total) {
        return total.multiply(BillingConstants.DEFAULT_DEPOSIT_RATE).setScale(0, RoundingMode.HALF_UP);
    }
}
