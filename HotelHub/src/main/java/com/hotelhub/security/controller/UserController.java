package com.hotelhub.security.controller;

import com.hotelhub.common.response.ApiResponse;
import com.hotelhub.security.domain.Role;
import com.hotelhub.security.domain.User;
import com.hotelhub.security.domain.UserStatus;
import com.hotelhub.security.dto.request.ChangePasswordRequest;
import com.hotelhub.security.dto.request.CreateStaffRequest;
import com.hotelhub.security.dto.request.UpdateProfileRequest;
import com.hotelhub.security.dto.request.UpdateUserRoleRequest;
import com.hotelhub.security.dto.response.UserResponse;
import com.hotelhub.security.mapper.UserMapper;
import com.hotelhub.security.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {
    @GetMapping("/staff/all")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<com.hotelhub.common.response.PageResponse<UserResponse>> searchStaff(
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) UserStatus status,
            @org.springframework.data.web.PageableDefault(size = 50, sort = "username")
            org.springframework.data.domain.Pageable pageable) {
        return ApiResponse.success(com.hotelhub.common.response.PageResponse.from(
                userService.searchStaff(role, status, pageable), userMapper::toResponse));
    }

    private final UserService userService;
    private final UserMapper userMapper;

    /**
     * Xem thông tin cá nhân của tài khoản hiện tại
     */
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<UserResponse>> getMyProfile(Authentication authentication) {
        String currentUsername = authentication.getName();
        User user = userService.findByUsername(currentUsername);
        return ResponseEntity.ok(ApiResponse.success(userMapper.toResponse(user)));
    }

    /**
     * Cập nhật họ tên, số điện thoại của chính mình
     */
    @PutMapping("/me")
    public ResponseEntity<ApiResponse<UserResponse>> updateMyProfile(
            Authentication authentication,
            @Valid @RequestBody UpdateProfileRequest request) {
        String currentUsername = authentication.getName();
        User updatedUser = userService.updateProfile(currentUsername, request);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật thông tin thành công", userMapper.toResponse(updatedUser)));
    }

    /**
     * Đổi mật khẩu tài khoản hiện tại
     */
    @PutMapping("/me/change-password")
    public ResponseEntity<ApiResponse<Void>> changeMyPassword(
            Authentication authentication,
            @Valid @RequestBody ChangePasswordRequest request) {
        String currentUsername = authentication.getName();
        userService.changePassword(currentUsername, request);
        return ResponseEntity.ok(ApiResponse.ok("Đổi mật khẩu thành công"));
    }

    /**
     * Tạo tài khoản nhân viên/quản lý mới
     * - ADMIN: Tạo được mọi quyền (MANAGER, RECEPTIONIST, HOUSEKEEPER...)
     * - MANAGER: Chỉ tạo được nhân viên cấp dưới (RECEPTIONIST, HOUSEKEEPER, ACCOUNTANT)
     */
    @PostMapping("/staff")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<ApiResponse<UserResponse>> createStaff(
            Authentication authentication,
            @Valid @RequestBody CreateStaffRequest request) {
        String currentUsername = authentication.getName();
        User newStaff = userService.createStaff(request, currentUsername);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Tạo mới tài khoản nhân viên thành công", userMapper.toResponse(newStaff)));
    }

    /**
     * Xem thông tin chi tiết một tài khoản theo Username
     */
    @GetMapping("/{username}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<ApiResponse<UserResponse>> getUserByUsername(@PathVariable String username) {
        User user = userService.findByUsername(username);
        return ResponseEntity.ok(ApiResponse.success(userMapper.toResponse(user)));
    }

    /**
     * Lấy danh sách nhân viên theo chức vụ/vai trò
     */
    @GetMapping("/staff")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ResponseEntity<ApiResponse<List<UserResponse>>> getStaffByRole(@RequestParam Role role) {
        List<User> staffList = userService.findActiveStaffByRole(role);
        return ResponseEntity.ok(ApiResponse.success(userMapper.toResponseList(staffList)));
    }

    /**
     * Phân quyền / Đổi vai trò cho nhân viên (Chỉ ADMIN tối cao mới được phân quyền)
     */
    @PutMapping("/{username}/roles")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<UserResponse>> updateRoles(
            @PathVariable String username,
            @Valid @RequestBody UpdateUserRoleRequest request) {
        User updatedUser = userService.updateRoles(username, request.getRoles());
        return ResponseEntity.ok(ApiResponse.success("Cập nhật quyền hạn thành công", userMapper.toResponse(updatedUser)));
    }

    /** Cập nhật thông tin liên hệ của nhân viên; các thay đổi về vai trò vẫn là một thao tác riêng biệt. */
    @PutMapping("/{username}/profile")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<UserResponse>> updateStaffProfile(
            @PathVariable String username,
            @Valid @RequestBody UpdateProfileRequest request) {
        User updatedUser = userService.updateProfile(username, request);
        return ResponseEntity.ok(ApiResponse.success(userMapper.toResponse(updatedUser)));
    }

    /**
     * Khóa hoặc Mở khóa tài khoản nhân viên (ACTIVE, LOCKED, INACTIVE)
     */
    @PatchMapping("/{username}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<ApiResponse<Void>> changeUserStatus(
            @PathVariable String username,
            @RequestParam UserStatus status) {
        userService.changeUserStatus(username, status);
        return ResponseEntity.ok(ApiResponse.ok("Cập nhật trạng thái tài khoản thành công"));
    }

    /**
     * Xóa mềm tài khoản nhân viên (Chỉ Quản trị viên tối cao)
     */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteUser(@PathVariable String id) {
        userService.deleteUser(id);
        return ResponseEntity.ok(ApiResponse.ok("Xóa tài khoản nhân viên thành công"));
    }
}
