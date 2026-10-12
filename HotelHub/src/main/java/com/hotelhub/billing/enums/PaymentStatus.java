package com.hotelhub.billing.enums;

import lombok.Getter;

@Getter
public enum PaymentStatus {
    PENDING("Chờ xử lý"),
    COMPLETED("Thanh toán thành công"),
    FAILED("Thanh toán thất bại"),
    REFUNDED("Đã hoàn tiền");

    private final String description;

    PaymentStatus(String description) {
        this.description = description;
    }
}
