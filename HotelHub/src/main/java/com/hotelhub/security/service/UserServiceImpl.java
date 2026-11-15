package com.hotelhub.security.service;

import com.hotelhub.aop.LogActivity;
import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.security.domain.Role;
import com.hotelhub.security.domain.User;
import com.hotelhub.security.domain.UserStatus;
import com.hotelhub.security.dto.request.ChangePasswordRequest;
import com.hotelhub.security.dto.request.CreateStaffRequest;
import com.hotelhub.security.dto.request.UpdateProfileRequest;
import com.hotelhub.security.exception.SecurityErrorCode;
import com.hotelhub.security.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {
    @Override
    @Transactional(readOnly = true)
    public Page<User> searchStaff(
            Role role, UserStatus status, Pageable pageable) {
        return userRepository.searchStaff(java.util.Set.of(Role.ADMIN, Role.MANAGER,
                Role.RECEPTIONIST, Role.HOUSEKEEPER, Role.ACCOUNTANT), role, status, pageable);
    }


    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional(readOnly = true)
    public User findById(String id) {
        return userRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new BusinessException(SecurityErrorCode.USER_NOT_FOUND, "Không tìm thấy người dùng với ID: " + id));
    }

    @Override
    @Transactional(readOnly = true)
    public User findByUsername(String username) {
        return userRepository.findByUsernameAndDeletedFalse(username)
                .orElseThrow(() -> new BusinessException(SecurityErrorCode.USER_NOT_FOUND, "Không tìm thấy người dùng với tài khoản: " + username));
    }

    @Override
    @Transactional(readOnly = true)
    public List<User> findActiveStaffByRole(Role role) {
        return userRepository.findAllByRoleAndStatus(role, UserStatus.ACTIVE);
    }

    @Override
    @Transactional
    @LogActivity(action = "CHANGE_USER_STATUS", description = "Thay đổi trạng thái tài khoản")
    public void changeUserStatus(String username, UserStatus newStatus) {
        User user = findByUsername(username);
        // Bảo vệ: Không cho phép khóa tài khoản admin gốc
        if ("admin".equalsIgnoreCase(user.getUsername()) && newStatus != UserStatus.ACTIVE) {
            throw new BusinessException(SecurityErrorCode.UNAUTHORIZED, "Không thể khóa tài khoản quản trị viên mặc định");
        }
        user.setStatus(newStatus);
        userRepository.save(user);
        log.info(">>> Đã cập nhật trạng thái tài khoản [{}] sang: [{}]", user.getUsername(), newStatus);
    }

    @Override
    @Transactional
    public void deleteUser(String id) {
        User user = findById(id);
        user.setDeleted(true); // Soft delete: Chỉ đánh dấu xóa, không xóa vật lý khỏi DB
        userRepository.save(user);
        log.info(">>> Đã xóa mềm tài khoản người dùng: [{}]", user.getUsername());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsById(String id) {
        return userRepository.existsById(id);
    }

    @Override
    @Transactional
    public User updateProfile(String username, UpdateProfileRequest request) {
        User user = userRepository.findByUsernameAndDeletedFalse(username)
                .orElseThrow(() -> new BusinessException(SecurityErrorCode.USER_NOT_FOUND));

        if (request.getPhoneNumber() != null
                && !request.getPhoneNumber().equals(user.getPhoneNumber())
                && userRepository.existsByPhoneNumber(request.getPhoneNumber()))
        {
            throw new BusinessException(SecurityErrorCode.PHONE_NUMBER_ALREADY_EXISTS);
        }

        user.setPhoneNumber(request.getPhoneNumber());
        user.setFullName(request.getFullName());

        return userRepository.save(user);

    }

    @Override
    @Transactional
    public User changePassword(String username, ChangePasswordRequest request) {
        User user = userRepository.findByUsernameAndDeletedFalse(username)
                .orElseThrow(() -> new BusinessException(SecurityErrorCode.USER_NOT_FOUND));

        // 1. Kiểm tra khớp confirm
        if (!request.getNewPassword().equals(request.getConfirmPassword())) {
            throw new BusinessException(SecurityErrorCode.INVALID_CREDENTIALS, "Mật khẩu xác nhận không khớp");
        }
        // 2. Kiểm tra mật khẩu cũ
        if (!passwordEncoder.matches(request.getOldPassword(), user.getPassword())) {
            throw new BusinessException(SecurityErrorCode.INVALID_CREDENTIALS, "Mật khẩu hiện tại không chính xác");
        }
        // 3. Kiểm tra trùng mật khẩu cũ
        if (passwordEncoder.matches(request.getNewPassword(), user.getPassword())) {
            throw new BusinessException(SecurityErrorCode.INVALID_CREDENTIALS, "Mật khẩu mới không được trùng với mật khẩu hiện tại");
        }

        user.setPassword(passwordEncoder.encode(request.getNewPassword()));

        log.info(">>> Người dùng [{}] đã đổi mật khẩu thành công", username);

        return userRepository.save(user);
    }

    @Override
    @Transactional
    @LogActivity(action = "CREATE_STAFF", description = "Tạo tài khoản nhân viên mới")
    public User createStaff(CreateStaffRequest request, String currentUsername) {
        // 1. Kiểm tra trùng Username
        if (userRepository.existsByUsername(request.getUsername())) {
            throw new BusinessException(SecurityErrorCode.USER_ALREADY_EXISTS, "Tên đăng nhập đã được sử dụng");
        }

        // 2. Kiểm tra trùng Email
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new BusinessException(SecurityErrorCode.USER_ALREADY_EXISTS, "Địa chỉ email đã được sử dụng");
        }

        // 3. Kiểm tra trùng Số điện thoại (nếu có nhập)
        if (request.getPhoneNumber() != null && !request.getPhoneNumber().isBlank()) {
            if (userRepository.existsByPhoneNumber(request.getPhoneNumber())) {
                throw new BusinessException(SecurityErrorCode.PHONE_NUMBER_ALREADY_EXISTS, "Số điện thoại đã được đăng ký");
            }
        }

        // 4. (Tùy chọn) Chặn Manager không được tạo Admin hoặc Manager
        // Lấy thông tin người đang thực hiện tạo
        User currentUser = findByUsername(currentUsername);
        boolean isCurrentAdmin = currentUser.hasRole(Role.ADMIN);

        if (!isCurrentAdmin) {
            boolean tryingToCreatePrivilegedRole = request.getRoles().contains(Role.ADMIN)
                    || request.getRoles().contains(Role.MANAGER);
            if (tryingToCreatePrivilegedRole) {
                throw new BusinessException(SecurityErrorCode.UNAUTHORIZED, "Bạn không có quyền tạo tài khoản Quản trị viên hoặc Quản lý");
            }
        }

        // 5. Khởi tạo đối tượng User mới
        User staff = new User();
        staff.setUsername(request.getUsername());
        staff.setPassword(passwordEncoder.encode(request.getPassword())); // 👈 Băm mật khẩu BCrypt
        staff.setEmail(request.getEmail());
        staff.setFullName(request.getFullName());
        staff.setPhoneNumber(request.getPhoneNumber());
        staff.setStatus(UserStatus.ACTIVE); // 👈 Kích hoạt tài khoản
        staff.setRoles(request.getRoles());

        // 6. Lưu xuống Database
        log.info(">>> Người dùng [{}] đã tạo nhân viên mới: [{}] với quyền: {}",
                currentUsername, staff.getUsername(), staff.getRoles());

        return userRepository.save(staff);
    }

    @Override
    @Transactional
    @LogActivity(action = "UPDATE_STAFF_ROLES", description = "Cập nhật vai trò nhân viên")
    public User updateRoles(String username, Set<Role> newRoles) {
        // 1. Kiểm tra danh sách quyền mới không được null hoặc rỗng
        if (newRoles == null || newRoles.isEmpty()) {
            throw new BusinessException(SecurityErrorCode.UNAUTHORIZED, "Tài khoản phải có ít nhất một vai trò hợp lệ");
        }

        // 2. Tìm người dùng trong database
        User user = userRepository.findByUsernameAndDeletedFalse(username)
                .orElseThrow(() -> new BusinessException(SecurityErrorCode.USER_NOT_FOUND, "Không tìm thấy người dùng: " + username));

        // 3. (Bảo vệ) Không cho phép tước quyền ADMIN của tài khoản 'admin' mặc định
        if ("admin".equalsIgnoreCase(user.getUsername()) && !newRoles.contains(Role.ADMIN)) {
            throw new BusinessException(SecurityErrorCode.UNAUTHORIZED, "Không thể tước quyền ADMIN của tài khoản quản trị viên mặc định");
        }

        // 4. Cập nhật tập quyền mới (Dùng new HashSet để tránh lỗi UnsupportedOperationException)
        user.setRoles(new HashSet<>(newRoles));

        // 5. Lưu xuống DB
        log.info(">>> Đã cập nhật quyền hạn cho tài khoản [{}] thành: {}", username, newRoles);
        return userRepository.save(user);
    }


}
