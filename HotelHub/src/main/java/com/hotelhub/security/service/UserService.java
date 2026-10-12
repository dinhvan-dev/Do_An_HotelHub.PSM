package com.hotelhub.security.service;

import com.hotelhub.security.domain.Role;
import com.hotelhub.security.domain.User;
import com.hotelhub.security.domain.UserStatus;

import java.util.List;

/**
 * Service quản lý thông tin tài khoản người dùng và nhân sự Resort.
 */
public interface UserService {

    /**
     * Tìm người dùng theo ID (trả về Entity để các module khác liên kết trực tiếp)
     */
    User findById(String id);

    /**
     * Tìm người dùng theo Username
     */
    User findByUsername(String username);

    /**
     * Lấy danh sách nhân viên đang hoạt động theo Vai trò (VD: Lấy toàn bộ Lễ tân hoặc Buồng phòng)
     */
    List<User> findActiveStaffByRole(Role role);

    /**
     * Khóa hoặc mở khóa tài khoản (Dành cho Quản trị viên)
     */
    void changeUserStatus(String id, UserStatus newStatus);

    /**
     * Xóa mềm tài khoản (Soft Delete)
     */
    void deleteUser(String id);

    /**
     * Kiểm tra người dùng có tồn tại theo ID hay không
     */
    boolean existsById(String id);
}