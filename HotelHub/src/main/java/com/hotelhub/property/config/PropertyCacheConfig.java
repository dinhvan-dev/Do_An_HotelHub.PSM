package com.hotelhub.property.config;

import org.springframework.boot.autoconfigure.cache.RedisCacheManagerBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;

import java.time.Duration;

/**
 * Cấu hình Cache riêng cho các danh mục dữ liệu của module Property.
 * Kế thừa cấu hình JSON serializer và disableCachingNullValues từ defaultRedisCacheConfiguration, chỉ ghi đè TTL 2 giờ.
 */
@Configuration
public class PropertyCacheConfig {

    @Bean
    public RedisCacheManagerBuilderCustomizer propertyCacheCustomizer(
            RedisCacheConfiguration defaultRedisCacheConfiguration) {
        return builder -> builder
                // Cấu hình TTL riêng 2 giờ cho dữ liệu của Property:
                .withCacheConfiguration("room_types", defaultRedisCacheConfiguration.entryTtl(Duration.ofHours(2)))
                .withCacheConfiguration("room_categories", defaultRedisCacheConfiguration.entryTtl(Duration.ofHours(2)));
    }
}