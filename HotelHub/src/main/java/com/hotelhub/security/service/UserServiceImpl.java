package com.hotelhub.security.service;

import com.hotelhub.common.exception.BusinessException;
import com.hotelhub.security.domain.Role;
import com.hotelhub.security.domain.User;
import com.hotelhub.security.domain.UserStatus;
import com.hotelhub.security.exception.SecurityErrorCode;
import com.hotelhub.security.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Hiện thực chi tiết nghiệp vụ quản lý tài khoản người dùng.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {


    private final UserRepository userRepository;

    @Override
    @Transactional(readOnly = true)
    public User findById(UUID id) {
        return userRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new BusinessException(SecurityErrorCode.USER_NOT_FOUND, "Không tìm thấy người dùng với ID: " + id));
    }

    @Override
    @Transactional(readOnly = true)
    public User findByUsername(String username) {
        return userRepository.findByUsername(username)
                .filter(user -> !user.isDeleted())
                .orElseThrow(() -> new BusinessException(SecurityErrorCode.USER_NOT_FOUND, "Không tìm thấy người dùng với tài khoản: " + username));
    }

    @Override
    @Transactional(readOnly = true)
    public List<User> findActiveStaffByRole(Role role) {
        return userRepository.findAllByRoleAndStatus(role, UserStatus.ACTIVE);
    }

    @Override
    @Transactional
    public void changeUserStatus(UUID id, UserStatus newStatus) {
        User user = findById(id);
        user.setStatus(newStatus);
        userRepository.save(user);
        log.info(">>> Đã cập nhật trạng thái tài khoản [{}] sang: [{}]", user.getUsername(), newStatus);
    }

    @Override
    @Transactional
    public void deleteUser(UUID id) {
        User user = findById(id);
        user.setDeleted(true); // Soft delete: Chỉ đánh dấu xóa, không xóa vật lý khỏi DB
        userRepository.save(user);
        log.info(">>> Đã xóa mềm tài khoản người dùng: [{}]", user.getUsername());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsById(UUID id) {
        return userRepository.existsById(id);
    }
}