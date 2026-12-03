package com.hotelhub.billing.enums;

import lombok.Getter;

@Getter
public enum WalletTransactionType {
    TOP_UP("Nạp tiền vào ví qua VNPAY"),
    BOOKING_PAYMENT("Thanh toán / Đặt cọc phòng bằng Ví"),
    BOOKING_REFUND("Hoàn tiền cọc hủy phòng vào Ví"),
    ADJUSTMENT("Điều chỉnh số dư ví");

    private final String description;

    WalletTransactionType(String description) {
        this.description = description;
    }
}
