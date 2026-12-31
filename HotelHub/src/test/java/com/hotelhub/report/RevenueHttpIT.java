package com.hotelhub.report;

import com.hotelhub.booking.scheduler.BookingExpirationWorker;
import com.hotelhub.notification.consumer.NotificationKafkaConsumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.redisson.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

/** Opt-in HTTP test. Only run via scripts/revenue-test/run_test.py. */
@EnabledIfEnvironmentVariable(named = "HH_TEST_DB", matches = "hh_revenue_[a-f0-9]{12}")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1", "spring.jpa.show-sql=false", "logging.level.root=WARN",
        "spring.kafka.admin.auto-create=false", "spring.kafka.bootstrap-servers=127.0.0.1:1",
        "spring.data.redis.port=1", "hotelhub.check-in.expiration-enabled=false",
        "spring.autoconfigure.exclude=org.redisson.spring.starter.RedissonAutoConfigurationV2",
        "app.admin.username=rev_admin", "app.admin.email=admin@example.test"
})
class RevenueHttpIT {
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwords;
    @MockitoBean RedissonClient redis;
    @MockitoBean org.springframework.data.redis.connection.RedisConnectionFactory redisConnection;
    @MockitoBean BookingExpirationWorker worker;
    @MockitoBean NotificationKafkaConsumer consumer;
    @MockitoBean KafkaTemplate<String, Object> kafka;

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry properties) {
        String db = System.getenv("HH_TEST_DB");
        String pgPort = System.getenv("PGPORT");
        if (!db.matches("hh_revenue_[a-f0-9]{12}") || !pgPort.matches("[0-9]+")) {
            throw new IllegalArgumentException("Expected a local revenue fixture");
        }
        String url = "jdbc:postgresql://127.0.0.1:" + pgPort + "/" + db;
        String secret = UUID.randomUUID().toString() + UUID.randomUUID();
        properties.add("spring.datasource.url", () -> url);
        properties.add("spring.datasource.username", () -> System.getenv("PGUSER"));
        properties.add("spring.datasource.password", () -> System.getenv("PGPASSWORD"));
        properties.add("jwt.secret", () -> secret);
        properties.add("app.admin.password", () -> secret.substring(0, 32));
    }

    @Test
    void runWorkflow() throws Exception {
        assertEquals(System.getenv("HH_TEST_DB"), jdbc.queryForObject("select current_database()", String.class));
        // Sequential requests only. No shared lock, sequence, queue or event broker.
        org.redisson.RedissonLock lock = mock(org.redisson.RedissonLock.class);
        when(lock.expireAsync(anyLong(), any(TimeUnit.class)))
                .thenReturn(new org.redisson.misc.CompletableFutureWrapper<>(true));
        when(lock.tryLock(anyLong(), anyLong(), any(TimeUnit.class))).thenReturn(true);
        when(lock.tryLock(anyLong(), any(TimeUnit.class))).thenReturn(true);
        when(redis.getLock(anyString())).thenReturn(lock);
        when(redis.getMultiLock(any(RLock[].class))).thenReturn(lock);
        RAtomicLong counter = mock(RAtomicLong.class);
        AtomicLong seq = new AtomicLong();
        when(counter.incrementAndGet()).thenAnswer(call -> seq.incrementAndGet());
        when(redis.getAtomicLong(anyString())).thenReturn(counter);
        RBlockingQueue<String> queue = mock(RBlockingQueue.class);
        when(redis.<String>getBlockingQueue(anyString())).thenReturn(queue);
        when(redis.getDelayedQueue(queue)).thenReturn(mock(RDelayedQueue.class));

        Path script = Path.of("../scripts/revenue-test/workflow.py").toAbsolutePath();
        ProcessBuilder command = new ProcessBuilder(System.getenv("HH_PYTHON"), "-u", script.toString(),
                Integer.toString(port));
        command.environment().put("HH_HASH", passwords.encode(System.getenv("HH_PASS")));
        command.redirectErrorStream(true).redirectOutput(Path.of(System.getenv("HH_OUT"), "workflow.log").toFile());
        assertEquals(0, command.start().waitFor(), "See workflow.log");
    }
}
