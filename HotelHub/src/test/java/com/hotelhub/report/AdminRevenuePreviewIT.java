package com.hotelhub.report;

import com.hotelhub.booking.scheduler.BookingExpirationWorker;
import com.hotelhub.common.config.DatabaseSchemaInitializer;
import com.hotelhub.notification.consumer.NotificationKafkaConsumer;
import com.hotelhub.security.config.DataInitializer;
import com.hotelhub.security.domain.CustomUserDetails;
import com.hotelhub.security.domain.Role;
import com.hotelhub.security.domain.User;
import com.hotelhub.security.domain.UserStatus;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.cache.CacheManager;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.Ordered;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Read-only scenario on the usual frontend. The existing backend still handles login and refresh. */
@EnabledIfEnvironmentVariable(named = "HH_ADMIN_PREVIEW_DB", matches = "hh_revenue_[a-f0-9]{12}")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, properties = {
        "server.port=8083", "server.address=127.0.0.1", "spring.jpa.hibernate.ddl-auto=none",
        "spring.datasource.hikari.read-only=true", "spring.jpa.show-sql=false",
        "spring.kafka.admin.auto-create=false", "spring.kafka.bootstrap-servers=127.0.0.1:1",
        "spring.data.redis.port=1", "hotelhub.check-in.expiration-enabled=false",
        "spring.autoconfigure.exclude=org.redisson.spring.starter.RedissonAutoConfigurationV2",
        "logging.level.root=WARN"
})
class AdminRevenuePreviewIT {
    @MockitoBean RedissonClient redis;
    @MockitoBean RedisConnectionFactory redisConnection;
    @MockitoBean BookingExpirationWorker worker;
    @MockitoBean NotificationKafkaConsumer consumer;
    @MockitoBean KafkaTemplate<String, Object> kafka;
    @MockitoBean DatabaseSchemaInitializer schema;
    @MockitoBean DataInitializer catalog;
    @Autowired JdbcTemplate jdbc;

    private static final String DB = System.getenv("HH_ADMIN_PREVIEW_DB");
    private static final String PORT = System.getenv("PGPORT");

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry properties) {
        if (!DB.matches("hh_revenue_[a-f0-9]{12}") || !PORT.matches("[0-9]{1,5}")) {
            throw new IllegalArgumentException("Local test database required");
        }
        properties.add("spring.datasource.url", () -> "jdbc:postgresql://127.0.0.1:" + PORT + "/" + DB);
    }

    @TestConfiguration
    static class PreviewConfig {
        @Bean @Primary
        CacheManager previewCache() { return new NoOpCacheManager(); }

        // JwtAuthenticationFilter verifies the normal app token. Load only active admin
        // identity and current roles from the original database, never a password.
        @Bean @Primary
        UserDetailsService previewIdentity() {
            var users = new JdbcTemplate(new DriverManagerDataSource(
                    "jdbc:postgresql://127.0.0.1:" + PORT + "/hotelhub?readOnly=true",
                    System.getenv("PGUSER"), System.getenv("PGPASSWORD")));
            return username -> users.query("""
                    select u.id,u.username,u.full_name,u.email,string_agg(r.role, ',') roles
                    from users u join user_roles r on r.user_id=u.id
                    where u.username=? and u.username='admin' and not u.is_deleted and u.status='ACTIVE'
                    group by u.id having bool_or(r.role='ADMIN')
                    """, (rs, i) -> CustomUserDetails.build(User.builder()
                    .userId(rs.getString("id")).username(rs.getString("username"))
                    .fullName(rs.getString("full_name")).email(rs.getString("email"))
                    .status(UserStatus.ACTIVE).roles(Arrays.stream(rs.getString("roles").split(","))
                            .map(Role::valueOf).collect(Collectors.toSet())).build()), username)
                    .stream().findFirst().orElseThrow(() -> new UsernameNotFoundException("Active admin required"));
        }

        @Bean
        FilterRegistrationBean<Filter> previewReadsOnly() {
            FilterRegistrationBean<Filter> filter = new FilterRegistrationBean<>((request, response, chain) -> {
                HttpServletRequest http = (HttpServletRequest) request;
                HttpServletResponse result = (HttpServletResponse) response;
                result.setHeader("X-HotelHub-Preview", DB);
                if (!"GET".equals(http.getMethod()) || http.getServletPath().startsWith("/api/auth/")
                        || http.getServletPath().contains("/vnpay")) {
                    result.sendError(405);
                    return;
                }
                chain.doFilter(request, response);
            });
            filter.setOrder(Ordered.HIGHEST_PRECEDENCE);
            return filter;
        }
    }

    @Test void serve() throws Exception {
        assertEquals(DB, jdbc.queryForObject("select current_database()", String.class));
        assertEquals(100, jdbc.queryForObject("select count(*) from guests where created_by='revenue-test'", Integer.class));
        System.out.println("Admin preview ready on 127.0.0.1:8083");
        Path signal = Path.of(System.getenv("HH_PREVIEW_SIGNAL"));
        while (Files.exists(signal)) Thread.sleep(1500);
    }
}
