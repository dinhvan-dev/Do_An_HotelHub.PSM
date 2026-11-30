package com.hotelhub.property.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Tự động đảm bảo 3 Partial Unique Index (WHERE is_deleted = false) cho module Property
 * mỗi khi ứng dụng khởi động sau khi Hibernate đã đồng bộ bảng.
 */
@Slf4j
@Order(1)
@Component
@RequiredArgsConstructor
public class PropertyIndexInitializer implements CommandLineRunner {

    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(String... args) {
        jdbcTemplate.execute("""
                CREATE UNIQUE INDEX IF NOT EXISTS uq_room_categories_code_active
                ON room_categories (code)
                WHERE is_deleted = false
                """);

        jdbcTemplate.execute("""
                CREATE UNIQUE INDEX IF NOT EXISTS uq_room_types_code_active
                ON room_types (code)
                WHERE is_deleted = false
                """);

        jdbcTemplate.execute("""
                CREATE UNIQUE INDEX IF NOT EXISTS uq_rooms_number_active
                ON rooms (room_number)
                WHERE is_deleted = false
                """);

        log.info(">>> [PropertyIndexInitializer] Đã đảm bảo đủ 3 Partial Unique Index cho phần phòng.");
    }
}
