package com.hotelhub.housekeeping.enums;

import lombok.Getter;

@Getter
public enum TaskStatus {

    PENDING("Chờ thực hiện / Chờ phân công nhân viên"),
    IN_PROGRESS("Đang tiến hành dọn phòng"),
    COMPLETED("Đã dọn xong hoàn tất"),
    CANCELLED("Đã hủy bỏ");

    private final String description;

    TaskStatus(String description) {
        this.description = description;
    }
}
