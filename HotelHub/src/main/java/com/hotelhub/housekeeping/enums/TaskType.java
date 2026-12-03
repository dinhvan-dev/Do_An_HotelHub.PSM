package com.hotelhub.housekeeping.enums;

import lombok.Getter;

@Getter
public enum TaskType {

    CHECKOUT_CLEAN("Dọn phòng trả - Thay toàn bộ ga gối, khử khuẩn, bổ sung minibar"),
    STAYOVER_CLEAN("Dọn phòng khách đang ở - Thu rác, làm lại giường, lau dọn nhẹ"),
    DEEP_CLEAN("Tổng vệ sinh định kỳ - Giặt thảm, rèm, kiểm tra kỹ thuật"),
    INSPECTION("Kiểm tra chất lượng vệ sinh phòng"),
    MINIBAR_CHECK("Kiểm minibar trước khi khách trả phòng");

    private final String description;

    TaskType(String description) {
        this.description = description;
    }

    public boolean requiresOccupiedRoom() {
        return this == STAYOVER_CLEAN || this == MINIBAR_CHECK;
    }
}
