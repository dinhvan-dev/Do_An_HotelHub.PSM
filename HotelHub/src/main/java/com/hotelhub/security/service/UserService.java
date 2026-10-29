package com.hotelhub.security.service;

import com.hotelhub.security.domain.Role;
import com.hotelhub.security.domain.User;
import com.hotelhub.security.domain.UserStatus;
import com.hotelhub.security.dto.request.ChangePasswordRequest;
import com.hotelhub.security.dto.request.CreateStaffRequest;
import com.hotelhub.security.dto.request.UpdateProfileRequest;

import java.util.List;
import java.util.Set;

public interface UserService {
    org.springframework.data.domain.Page<com.hotelhub.security.domain.User> searchStaff(
            com.hotelhub.security.domain.Role role,
            com.hotelhub.security.domain.UserStatus status,
            org.springframework.data.domain.Pageable pageable);

    /**
     * Tìm người dùng theo ID (trả về Entity để các module khác liên kết trực tiếp)
     */
    User findById(String id);

    /**
     * Tìm người dùng theo Username
     */
    User findByUsername(String username);

    /**
     * Lấy danh sách nhân viên đang hoạt động theo Vai trò (VD: Lấy toàn bộ Lễ tân
     * hoặc Buồng phòng)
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

    User updateProfile(String username, UpdateProfileRequest request);

    User changePassword(String username, ChangePasswordRequest request);

    User createStaff(CreateStaffRequest request, String currentUser);

    User updateRoles(String username, Set<Role> newRoles);

}
