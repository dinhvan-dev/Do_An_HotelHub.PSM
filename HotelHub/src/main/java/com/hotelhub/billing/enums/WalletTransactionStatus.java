package com.hotelhub.billing.enums;

import lombok.Getter;

@Getter
public enum WalletTransactionStatus {
    PENDING("Chờ xác nhận"),
    COMPLETED("Thành công"),
    FAILED("Thất bại");

    private final String description;

    WalletTransactionStatus(String description) {
        this.description = description;
    }
}
