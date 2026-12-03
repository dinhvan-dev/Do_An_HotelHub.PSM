package com.hotelhub.property.domain;

import lombok.Getter;

@Getter
public enum RoomStatus {

    VACANT_CLEAN("Phòng trống sạch, sẵn sàng đón khách"),
    VACANT_DIRTY("Phòng trống bẩn, đang chờ dọn dẹp"),
    CLEANING("Phòng trống đang được dọn hoặc kiểm tra"),
    OCCUPIED("Đang có khách lưu trú"),
    MAINTENANCE("Đang bảo trì, tạm ngừng phục vụ");

    private final String description;

    RoomStatus(String description) {
        this.description = description;
    }

    /**
     * Tiện ích kiểm tra nhanh: Chỉ phòng VACANT_CLEAN mới đủ điều kiện Check-in đón khách.
     */
    public boolean isAvailableForCheckIn() {
        return this == VACANT_CLEAN;
    }
}
