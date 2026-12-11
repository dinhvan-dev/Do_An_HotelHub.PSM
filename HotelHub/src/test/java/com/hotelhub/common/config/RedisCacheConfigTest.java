package com.hotelhub.common.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotelhub.common.response.PageResponse;
import com.hotelhub.property.config.PropertyCacheConfig;
import com.hotelhub.property.domain.LodgingKind;
import com.hotelhub.property.domain.RoomViewType;
import com.hotelhub.property.dto.response.RoomCategoryResponse;
import com.hotelhub.property.dto.response.RoomTypeResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.cache.RedisCacheManagerBuilderCustomizer;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.RedisSerializationContext;

import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RedisCacheConfigTest {

    @Test
    void propertyCacheCustomizerAppliesTwoHourTtlAndJsonSerializationToCacheManager() {
        ObjectMapper appMapper = new JacksonConfig().objectMapper();
        RedisConfig redisConfig = new RedisConfig();
        PropertyCacheConfig propertyCacheConfig = new PropertyCacheConfig();

        RedisCacheConfiguration defaultConfig = redisConfig.defaultRedisCacheConfiguration(appMapper);
        RedisCacheManagerBuilderCustomizer propertyCustomizer =
                propertyCacheConfig.propertyCacheCustomizer(defaultConfig);

        @SuppressWarnings("unchecked")
        ObjectProvider<RedisCacheManagerBuilderCustomizer> provider = mock(ObjectProvider.class);
        when(provider.orderedStream()).thenReturn(Stream.of(propertyCustomizer));

        RedisConnectionFactory connectionFactory = mock(RedisConnectionFactory.class);
        RedisCacheManager manager = (RedisCacheManager) redisConfig.cacheManager(connectionFactory, defaultConfig, provider);
        manager.afterPropertiesSet();

        Map<String, RedisCacheConfiguration> cacheConfigs = manager.getCacheConfigurations();
        assertThat(cacheConfigs).containsKeys("room_types", "room_categories");
        assertThat(cacheConfigs.get("room_types").getTtlFunction().getTimeToLive(null, null)).isEqualTo(Duration.ofHours(2));
        assertThat(cacheConfigs.get("room_categories").getTtlFunction().getTimeToLive(null, null)).isEqualTo(Duration.ofHours(2));
        assertThat(defaultConfig.getTtlFunction().getTimeToLive(null, null)).isEqualTo(Duration.ofMinutes(30));

        // Kiểm chứng round-trip tuần tự hóa JSON cho Java record, List và PageResponse
        RedisSerializationContext.SerializationPair<Object> valuePair =
                cacheConfigs.get("room_types").getValueSerializationPair();

        Instant now = Instant.parse("2026-11-30T02:00:00Z");
        RoomCategoryResponse category = new RoomCategoryResponse(
                "cat-1", "cat-1", "STD", "Standard", "Desc", 1, "https://img/std.jpg", true, 2L, now, now
        );
        RoomTypeResponse roomType = new RoomTypeResponse(
                "rt-1", "rt-1", "Standard Nature Room", "RT_STD", "Desc",
                "cat-1", "STD", "Standard", 1, "1 Queen", RoomViewType.GARDEN,
                new BigDecimal("500000"), 2, 1, 1, 26.0, "https://img/std.jpg", true,
                new LinkedHashSet<>(List.of("Wi-Fi", "TV")),
                new ArrayList<>(List.of("https://img/std.jpg")),
                now, now, LodgingKind.VILLA, 2
        );
        List<RoomCategoryResponse> categoryList = new ArrayList<>(List.of(category));
        PageResponse<RoomTypeResponse> roomTypePage = PageResponse.<RoomTypeResponse>builder()
                .items(new ArrayList<>(List.of(roomType)))
                .pageNo(1)
                .pageSize(10)
                .totalElements(1)
                .totalPages(1)
                .isFirst(true)
                .isLast(true)
                .hasNext(false)
                .build();

        assertRoundTrip(valuePair, category);
        assertRoundTrip(valuePair, categoryList);
        assertRoundTrip(valuePair, roomType);
        Object restoredPage = roundTrip(valuePair, roomTypePage);
        assertThat(restoredPage).isInstanceOf(PageResponse.class);
        @SuppressWarnings("unchecked")
        PageResponse<RoomTypeResponse> typedPage = (PageResponse<RoomTypeResponse>) restoredPage;
        assertThat(typedPage.getItems()).hasSize(1);
        assertThat(typedPage.getItems().getFirst()).isEqualTo(roomType);
    }

    private void assertRoundTrip(RedisSerializationContext.SerializationPair<Object> pair, Object original) {
        Object restored = roundTrip(pair, original);
        assertThat(restored).isEqualTo(original);
    }

    private Object roundTrip(RedisSerializationContext.SerializationPair<Object> pair, Object original) {
        ByteBuffer buffer = pair.write(original);
        return pair.read(buffer);
    }
}
