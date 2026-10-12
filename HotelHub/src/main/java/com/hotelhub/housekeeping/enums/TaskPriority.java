package com.hotelhub.housekeeping.enums;

import lombok.Getter;

@Getter
public enum TaskPriority {

    LOW("Ưu tiên thấp - Dọn phòng trống hoặc định kỳ"),
    NORMAL("Bình thường - Dọn theo lịch trong ca làm việc"),
    HIGH("Ưu tiên cao - Phòng cần dọn sớm"),
    URGENT("Khẩn cấp - Khách sắp đến nhận phòng (Rush Room)");

    private final String description;

    TaskPriority(String description) {
        this.description = description;
    }
}
