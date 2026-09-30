package com.hotelhub.security.config;

import com.hotelhub.security.domain.Role;
import com.hotelhub.security.domain.User;
import com.hotelhub.security.domain.UserStatus;
import com.hotelhub.security.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

/**
 * Khởi tạo dữ liệu ban đầu cho hệ thống khi ứng dụng khởi động.
 * Tự động tạo tài khoản Admin mặc định từ cấu hình application.yaml nếu trong DB chưa có.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.admin.username:admin}")
    private String adminUsername;

    @Value("${app.admin.password:admin123@}")
    private String adminPassword;

    @Value("${app.admin.email:admin@hotelhub.com}")
    private String adminEmail;

    @Override
    @Transactional
    public void run(String... args) {
        initDefaultAdmin();
    }

    /**
     * Khởi tạo tài khoản Quản trị viên (Admin) mặc định
     */
    private void initDefaultAdmin() {
        // 1. Kiểm tra xem tài khoản Admin đã tồn tại trong Database chưa
        if (!userRepository.existsByUsername(adminUsername)) {
            log.info(">>> Chưa tìm thấy tài khoản Admin trong CSDL. Bắt đầu khởi tạo tài khoản mặc định...");

            // 2. Tạo đối tượng User với quyền ADMIN và MANAGER
            User admin = new User();
            admin.setUsername(adminUsername);
            admin.setPassword(passwordEncoder.encode(adminPassword)); // Băm mật khẩu bằng BCrypt
            admin.setEmail(adminEmail);
            admin.setFullName("Quản trị viên hệ thống");
            admin.setPhoneNumber("0900000000");
            admin.setStatus(UserStatus.ACTIVE);
            admin.setRoles(Set.of(Role.ADMIN, Role.MANAGER));


            // 3. Lưu vào Database (bảng users và bảng user_roles)
            userRepository.save(admin);

            log.info(">>> Khởi tạo thành công tài khoản Admin mặc định: [{}] với email: [{}]", adminUsername, adminEmail);
        } else {
            log.info(">>> Tài khoản Admin [{}] đã tồn tại trong CSDL. Bỏ qua khởi tạo.", adminUsername);
        }
    }
}