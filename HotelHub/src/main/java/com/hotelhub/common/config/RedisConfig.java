package com.hotelhub.common.config;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import com.fasterxml.jackson.databind.jsontype.PolymorphicTypeValidator;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.cache.RedisCacheManagerBuilderCustomizer;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.time.Duration;

/**
 * Cấu hình Redis hạ tầng dùng chung.
 * Cung cấp RedisTemplate, RedisCacheConfiguration mặc định và RedisCacheManager áp dụng đủ các Customizer.
 */
@Configuration
@EnableCaching
public class RedisConfig {

    /**
     * Tạo serializer JSON riêng cho Redis từ bản sao ObjectMapper (không làm ảnh hưởng REST JSON),
     * hỗ trợ polymorphic typing cho cả POJO lẫn Java record.
     */
    private GenericJackson2JsonRedisSerializer createJsonRedisSerializer(ObjectMapper objectMapper) {
        ObjectMapper redisMapper = objectMapper.copy();
        PolymorphicTypeValidator ptv = BasicPolymorphicTypeValidator.builder()
                .allowIfBaseType(Object.class)
                .build();

        ObjectMapper.DefaultTypeResolverBuilder typeResolver =
                new ObjectMapper.DefaultTypeResolverBuilder(ObjectMapper.DefaultTyping.NON_FINAL, ptv) {
                    @Override
                    public boolean useForType(JavaType t) {
                        JavaType target = t;
                        while (target.isArrayType()) {
                            target = target.getContentType();
                        }
                        if (target.isRecordType()) {
                            return true;
                        }
                        return super.useForType(t);
                    }
                };
        typeResolver.init(JsonTypeInfo.Id.CLASS, null);
        typeResolver.inclusion(JsonTypeInfo.As.PROPERTY);
        redisMapper.setDefaultTyping(typeResolver);

        return new GenericJackson2JsonRedisSerializer(redisMapper);
    }

    @Bean
    public RedisTemplate<String, Object> redisTemplate(
            RedisConnectionFactory connectionFactory,
            ObjectMapper objectMapper) {

        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);

        StringRedisSerializer stringSerializer = new StringRedisSerializer();
        template.setKeySerializer(stringSerializer);
        template.setHashKeySerializer(stringSerializer);

        GenericJackson2JsonRedisSerializer jsonSerializer = createJsonRedisSerializer(objectMapper);
        template.setValueSerializer(jsonSerializer);
        template.setHashValueSerializer(jsonSerializer);

        template.afterPropertiesSet();
        return template;
    }

    /**
     * Cấu hình RedisCacheConfiguration mặc định (TTL 30 phút, không cache null, tuần tự hóa JSON).
     * Các module khác có thể inject bean này trong RedisCacheManagerBuilderCustomizer để ghi đè TTL riêng.
     */
    @Bean
    public RedisCacheConfiguration defaultRedisCacheConfiguration(ObjectMapper objectMapper) {
        GenericJackson2JsonRedisSerializer jsonSerializer = createJsonRedisSerializer(objectMapper);
        return RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(Duration.ofMinutes(30))
                .disableCachingNullValues()
                .serializeKeysWith(RedisSerializationContext.SerializationPair.fromSerializer(new StringRedisSerializer()))
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(jsonSerializer));
    }

    @Bean
    public CacheManager cacheManager(
            RedisConnectionFactory connectionFactory,
            RedisCacheConfiguration defaultRedisCacheConfiguration,
            ObjectProvider<RedisCacheManagerBuilderCustomizer> customizers) {

        RedisCacheManager.RedisCacheManagerBuilder builder = RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(defaultRedisCacheConfiguration);

        customizers.orderedStream().forEach(customizer -> customizer.customize(builder));

        return builder.build();
    }
}