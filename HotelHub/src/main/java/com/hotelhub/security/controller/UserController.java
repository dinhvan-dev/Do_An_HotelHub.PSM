package com.hotelhub.security.controller;

import com.hotelhub.common.response.ApiResponse;
import com.hotelhub.security.domain.Role;
import com.hotelhub.security.domain.User;
import com.hotelhub.security.dto.response.UserResponse;
import com.hotelhub.security.mapper.UserMapper;
import com.hotelhub.security.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final UserMapper userMapper; // Inject mapper

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<ApiResponse<UserResponse>> getUserById(@PathVariable UUID id) {
        User user = userService.findById(id);
        // MapStruct tự lo toàn bộ logic chuyển đổi và null check:
        return ResponseEntity.ok(ApiResponse.success(userMapper.toResponse(user)));
    }

    @GetMapping("/staff")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'RECEPTIONIST')")
    public ResponseEntity<ApiResponse<List<UserResponse>>> getStaffByRole(@RequestParam Role role) {
        List<User> staffList = userService.findActiveStaffByRole(role);
        // Tự động map cả List trong 1 nốt nhạc:
        return ResponseEntity.ok(ApiResponse.success(userMapper.toResponseList(staffList)));
    }
}
