package com.hotelhub.security.repository;

import com.hotelhub.security.domain.Role;
import com.hotelhub.security.domain.User;
import com.hotelhub.security.domain.UserStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Repository thao tác với bảng users trong cơ sở dữ liệu.
 */
@Repository
public interface UserRepository extends JpaRepository<User, String> {
    @Query("SELECT DISTINCT u FROM User u JOIN u.roles r WHERE u.deleted = false " +
            "AND r IN :staffRoles AND (:role IS NULL OR :role MEMBER OF u.roles) " +
            "AND (:status IS NULL OR u.status = :status)")
    Page<User> searchStaff(
            @Param("staffRoles") Set<Role> staffRoles,
            @Param("role") Role role, @Param("status") UserStatus status,
            Pageable pageable);

    /**
     * Tìm người dùng theo username chính xác
     */
    Optional<User> findByUsername(String username);

    @Query("SELECT u FROM User  u WHERE u.username = :username AND u.deleted = false")
    Optional<User> findByUsernameAndDeletedFalse(@Param("username")String username);

    /**
     * Tìm người dùng theo email chính xác
     */
    Optional<User> findByEmail(String email);

    /**
     * Cho phép đăng nhập bằng cả Username HOẶC Email (trải nghiệm người dùng tốt hơn)
     */
    @Query("SELECT u FROM User u WHERE (u.username = :loginIdentifier OR u.email = :loginIdentifier) AND u.deleted = false")
    Optional<User> findByUsernameOrEmail(@Param("loginIdentifier") String loginIdentifier);

    /**
     * Tìm người dùng theo ID và đảm bảo chưa bị xóa mềm (Soft Delete)
     */
    Optional<User> findByIdAndDeletedFalse(String id);

    /**
     * Kiểm tra username đã tồn tại chưa
     */
    boolean existsByUsername(String username);

    /**
     * Kiểm tra email đã tồn tại chưa
     */
    boolean existsByEmail(String email);

    /**
     * Kiểm tra số điện thoại đã được đăng ký chưa
     */
    boolean existsByPhoneNumber(String phoneNumber);

    /**
     * Lấy danh sách nhân viên theo một Vai trò cụ thể và Trạng thái hoạt động.
     * Rất hữu ích cho module Housekeeping (tìm nhân viên buồng phòng)
     * hoặc FrontOffice (tìm danh sách lễ tân đang trực).
     */
    @Query("SELECT u FROM User u JOIN u.roles r WHERE r = :role AND u.status = :status AND u.deleted = false")
    List<User> findAllByRoleAndStatus(@Param("role") Role role, @Param("status") UserStatus status);
}
