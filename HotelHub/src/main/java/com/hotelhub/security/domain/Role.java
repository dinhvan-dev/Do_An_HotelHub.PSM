package com.hotelhub.security.domain;

import lombok.Getter;

/**
 * Định nghĩa danh sách các vai trò (Roles) và quyền hạn trong hệ thống HotelHub PMS.
 * Phục vụ phân quyền RBAC (Role-Based Access Control) cho Spring Security.
 */
@Getter
public enum Role {

    ADMIN("Quản trị viên hệ thống"),
    MANAGER("Quản lý khu nghỉ dưỡng"),
    RECEPTIONIST("Nhân viên lễ tân"),
    HOUSEKEEPER("Nhân viên buồng phòng"),
    ACCOUNTANT("Nhân viên kế toán"),
    GUEST("Khách hàng nghỉ dưỡng");

    private final String description;

    Role(String description) {
        this.description = description;
    }

    /**
     * Chuẩn hóa tên quyền hạn theo tiền tố "ROLE_" của Spring Security.
     * Ví dụ: "ROLE_ADMIN", "ROLE_RECEPTIONIST".
     */
    public String getAuthority() {
        return "ROLE_" + this.name();
    }

    /**
     * Chuyển đổi an toàn từ chuỗi String sang Enum Role (không phân biệt hoa thường)
     */
    public static Role fromString(String roleName) {
        if (roleName == null || roleName.isBlank()) {
            return null;
        }
        String cleanName = roleName.trim().toUpperCase();
        if (cleanName.startsWith("ROLE_")) {
            cleanName = cleanName.substring(5);
        }
        for (Role role : values()) {
            if (role.name().equals(cleanName)) {
                return role;
            }
        }
        throw new IllegalArgumentException("Không tìm thấy vai trò hợp lệ với tên: " + roleName);
    }
}