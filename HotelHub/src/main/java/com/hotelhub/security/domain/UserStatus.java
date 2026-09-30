package com.hotelhub.security.domain;

public enum UserStatus {
    ACTIVE,     // Đang hoạt động bình thường
    INACTIVE,   // Chưa kích hoạt (chờ xác thực email/sđt)
    LOCKED      // Bị khóa (do vi phạm hoặc admin khóa tạm thời)
}