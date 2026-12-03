package com.hotelhub.billing.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Hibernate ddl-auto=update không tự sửa các ràng buộc CHECK cho cột enum trên bảng đã tồn tại.
 * Initializer này đồng bộ lại CHECK constraint của bảng payments để luôn chấp nhận
 * PaymentMethod.WALLET và PaymentType.FULL_PAYMENT mỗi khi ứng dụng khởi động.
 */
@Slf4j
@Order(2)
@Component
@RequiredArgsConstructor
public class BillingSchemaInitializer implements CommandLineRunner {

    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(String... args) {
        jdbcTemplate.execute("""
                ALTER TABLE payments
                DROP CONSTRAINT IF EXISTS payments_payment_method_check
                """);
        jdbcTemplate.execute("""
                ALTER TABLE payments
                ADD CONSTRAINT payments_payment_method_check
                CHECK (payment_method IN ('VN_PAY', 'WALLET', 'CASH'))
                """);

        jdbcTemplate.execute("""
                ALTER TABLE payments
                DROP CONSTRAINT IF EXISTS payments_payment_type_check
                """);
        jdbcTemplate.execute("""
                ALTER TABLE payments
                ADD CONSTRAINT payments_payment_type_check
                CHECK (payment_type IN ('DEPOSIT', 'FULL_PAYMENT', 'SETTLEMENT', 'REFUND', 'ADDITIONAL'))
                """);

        log.info(">>> [BillingSchemaInitializer] Đã đồng bộ CHECK constraint payments (WALLET, FULL_PAYMENT).");
    }
}
