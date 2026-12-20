package com.hotelhub.billing.enums;

import lombok.Getter;

@Getter
public enum PaymentMethod {
    VN_PAY("Thanh toán qua VN PAY"),
    CASH("Thanh toán bằng tiền mặt"),
    BANK_TRANSFER("Chuyển khoản ngân hàng tại quầy"),
    WALLET("Thanh toán bằng Ví HotelHub");

    private final String description;

    PaymentMethod(String description) {
        this.description = description;
    }
}
