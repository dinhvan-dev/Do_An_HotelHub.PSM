package com.hotelhub.property.domain;

import lombok.Getter;

/**
 * Trạng thái vận hành của căn lưu trú vật lý (Villa/Bungalow/Phòng).
 * Các quy tắc chuyển đổi trạng thái sẽ được kiểm tra linh hoạt tại Service theo quyền hạn người dùng.
 */
@Getter
public enum RoomStatus {

    VACANT_CLEAN("Phòng trống sạch, sẵn sàng đón khách"),
    VACANT_DIRTY("Phòng trống bẩn, đang chờ dọn dẹp"),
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