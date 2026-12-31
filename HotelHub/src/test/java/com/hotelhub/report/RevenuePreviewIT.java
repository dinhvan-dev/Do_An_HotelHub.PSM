package com.hotelhub.report;

import com.hotelhub.booking.scheduler.BookingExpirationWorker;
import com.hotelhub.common.config.DatabaseSchemaInitializer;
import com.hotelhub.notification.consumer.NotificationKafkaConsumer;
import com.hotelhub.security.config.DataInitializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Local dashboard over an existing scenario. No seeding, message delivery or automatic cancellation. */
@EnabledIfEnvironmentVariable(named = "HH_PREVIEW_DB", matches = "hh_revenue_[a-f0-9]{12}")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, properties = {
        "server.port=8082", "server.address=127.0.0.1", "spring.jpa.hibernate.ddl-auto=none",
        "spring.jpa.show-sql=false", "spring.kafka.admin.auto-create=false",
        "spring.kafka.bootstrap-servers=127.0.0.1:1", "spring.data.redis.port=1",
        "spring.autoconfigure.exclude=org.redisson.spring.starter.RedissonAutoConfigurationV2",
        "hotelhub.check-in.expiration-enabled=false", "logging.level.root=WARN"
})
class RevenuePreviewIT {
    @MockitoBean RedissonClient redis;
    @MockitoBean RedisConnectionFactory redisConnection;
    @MockitoBean BookingExpirationWorker worker;
    @MockitoBean NotificationKafkaConsumer consumer;
    @MockitoBean KafkaTemplate<String, Object> kafka;
    @MockitoBean DatabaseSchemaInitializer schema;
    @MockitoBean DataInitializer catalog;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry properties) {
        String db = System.getenv("HH_PREVIEW_DB");
        String port = System.getenv("PGPORT");
        if (!db.matches("hh_revenue_[a-f0-9]{12}") || !port.matches("[0-9]{1,5}")) {
            throw new IllegalArgumentException("Expected a local test database");
        }
        String secret = UUID.randomUUID().toString() + UUID.randomUUID();
        properties.add("spring.datasource.url", () -> "jdbc:postgresql://127.0.0.1:" + port + "/" + db);
        properties.add("jwt.secret", () -> secret);
    }

    @Test
    void preview() throws Exception {
        assertEquals(System.getenv("HH_PREVIEW_DB"), jdbc.queryForObject("select current_database()", String.class));
        assertEquals(100, jdbc.queryForObject("select count(*) from guests where created_by='revenue-test'", Integer.class));
        Path signal = Path.of(System.getenv("HH_PREVIEW_SIGNAL"));
        assertEquals(1, jdbc.update("""
            update users u set password=? where u.username='rev_acc' and u.created_by='revenue-test'
            and exists (select 1 from user_roles r where r.user_id=u.id and r.role='ACCOUNTANT')
            """, encoder.encode(System.getenv("HH_PREVIEW_PASSWORD"))));
        System.out.println("Revenue preview ready on 127.0.0.1:8082");
        while (Files.exists(signal)) Thread.sleep(1500);
    }
}
