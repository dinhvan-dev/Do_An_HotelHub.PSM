package com.hotelhub.billing.enums;

import lombok.Getter;

@Getter
public enum PaymentType {

    DEPOSIT("Thanh toán tiền cọc giữ chỗ"),
    FULL_PAYMENT("Thanh toán toàn bộ 100% tiền phòng"),
    SETTLEMENT("Thanh toán tất toán khi trả phòng"),
    REFUND("Hoàn trả tiền cọc"),
    ADDITIONAL("Thanh toán phụ thu phát sinh");

    private final String description;

    PaymentType(String description) {
        this.description = description;
    }
}