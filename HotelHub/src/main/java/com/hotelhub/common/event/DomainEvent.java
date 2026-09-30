package com.hotelhub.common.event;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/**
 * Lớp trừu tượng cơ sở (Base Class) cho tất cả Domain Events trong hệ thống.
 * Áp dụng chuẩn CloudEvents/Envelope Pattern: gồm Metadata định danh và Payload dữ liệu.
 *
 * @param <T> Kiểu dữ liệu payload của sự kiện
 */
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public abstract class DomainEvent<T> implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * Thông tin siêu dữ liệu (ID sự kiện, loại sự kiện, thời gian, người thực hiện, traceId)
     */
    private EventMetadata metadata;

    /**
     * Dữ liệu chính mang theo của sự kiện (thường là DTO hoặc Snapshot trạng thái)
     */
    private T payload;

    /**
     * Constructor tiện ích tạo nhanh event với payload và tự sinh metadata
     */
    protected DomainEvent(String eventType, String triggeredBy, T payload) {
        this.metadata = EventMetadata.builder()
                .eventId(UUID.randomUUID().toString())
                .eventType(eventType)
                .occurredAt(Instant.now())
                .triggeredBy(triggeredBy)
                .build();
        this.payload = payload;
    }

    /**
     * Constructor tiện ích với correlationId phục vụ Distributed Tracing
     */
    protected DomainEvent(String eventType, String triggeredBy, String correlationId, T payload) {
        this.metadata = EventMetadata.builder()
                .eventId(UUID.randomUUID().toString())
                .eventType(eventType)
                .occurredAt(Instant.now())
                .triggeredBy(triggeredBy)
                .correlationId(correlationId)
                .build();
        this.payload = payload;
    }
}