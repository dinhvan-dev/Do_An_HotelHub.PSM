package com.hotelhub.common.config;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;

/** Khởi tạo phân khu chuẩn và các ràng buộc PostgreSQL sau khi JPA đồng bộ bảng. */
@Component
@Order(0)
@RequiredArgsConstructor
public class DatabaseSchemaInitializer implements CommandLineRunner {

    private final DataSource dataSource;

    @Override
    @Transactional
    public void run(String... args) {
        var scripts = new ResourceDatabasePopulator(
                new ClassPathResource("db/seed-resort-zones.sql"),
                new ClassPathResource("db/schema-resort.sql"));
        scripts.setSqlScriptEncoding("UTF-8");
        scripts.execute(dataSource);

        // Giữ nguyên dấu chấm phẩy trong các khối PL/pgSQL.
        var rooms = new ResourceDatabasePopulator(new ClassPathResource("db/room-integrity.sql"));
        rooms.setSqlScriptEncoding("UTF-8");
        rooms.setSeparator(ScriptUtils.EOF_STATEMENT_SEPARATOR);
        rooms.execute(dataSource);
    }
}
