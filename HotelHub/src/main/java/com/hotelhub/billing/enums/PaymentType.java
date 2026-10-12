package com.hotelhub.billing.enums;

import lombok.Getter;

@Getter
public enum PaymentType {

    DEPOSIT("Thanh toán tiền cọc giữ chỗ"),
    SETTLEMENT("Thanh toán tất toán khi trả phòng"),
    REFUND("Hoàn trả tiền cọc"),
    ADDITIONAL("Thanh toán phụ thu phát sinh");

    private final String description;

    PaymentType(String description) {
        this.description = description;
    }
}