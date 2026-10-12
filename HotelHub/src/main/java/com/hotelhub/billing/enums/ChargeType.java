package com.hotelhub.billing.enums;

import lombok.Getter;

@Getter
public enum ChargeType {

    ROOM_CHARGE("Tiền phòng tiêu chuẩn"),
    EXTRA_GUEST("Phụ thu thêm người (vượt tiêu chuẩn phòng)"),
    MINIBAR("Đồ ăn / thức uống minibar trong phòng"),
    LAUNDRY("Dịch vụ giặt ủi"),
    EARLY_CHECKIN("Phụ thu nhận phòng sớm"),
    LATE_CHECKOUT("Phụ thu trả phòng muộn"),
    DAMAGE_FEE("Bồi thường hư hại tài sản (mất thẻ, vỡ đồ...)"),
    OTHER("Dịch vụ phát sinh khác");

    private final String description;

    ChargeType(String description) {
        this.description = description;
    }
}