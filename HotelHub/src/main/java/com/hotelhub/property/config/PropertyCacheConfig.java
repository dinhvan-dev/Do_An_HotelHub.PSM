package com.hotelhub.property.config;

import org.springframework.boot.autoconfigure.cache.RedisCacheManagerBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;

import java.time.Duration;

/**
 * Cấu hình Cache riêng cho các danh mục dữ liệu của module Property.
 */
@Configuration
public class PropertyCacheConfig {

    @Bean
    public RedisCacheManagerBuilderCustomizer propertyCacheCustomizer() {
        return builder -> builder
                // Cấu hình TTL riêng cho dữ liệu của Property:
                .withCacheConfiguration("room_types", RedisCacheConfiguration.defaultCacheConfig().entryTtl(Duration.ofHours(2)))
                .withCacheConfiguration("room_categories", RedisCacheConfiguration.defaultCacheConfig().entryTtl(Duration.ofHours(2)));
    }
}