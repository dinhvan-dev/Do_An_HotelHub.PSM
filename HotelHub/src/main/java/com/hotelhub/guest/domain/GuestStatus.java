package com.hotelhub.guest.domain;

public enum GuestStatus {
    ACTIVE,         // Bình thường, hợp lệ
    BLACKLISTED,    // Danh sách đen (quậy phá, nợ xấu... -> cảnh báo/chặn khi booking)
    INACTIVE        // Tạm khóa hồ sơ
}