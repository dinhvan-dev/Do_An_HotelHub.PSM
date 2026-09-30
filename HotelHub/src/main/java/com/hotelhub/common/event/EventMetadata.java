package com.hotelhub.common.event;

import lombok.*;

import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventMetadata {

    /**
     * ID duy nhất của event.
     * Dùng để định danh event và hỗ trợ idempotency/deduplication.
     */
    @Builder.Default
    private String eventId = UUID.randomUUID().toString();

    /**
     * Loại event.
     */
    private String eventType;

    /**
     * Thời điểm event xảy ra.
     */
    @Builder.Default
    private Instant occurredAt = Instant.now();

    /**
     * Actor tạo ra event.
     */
    private String triggeredBy;

    /**
     * ID dùng để trace một request/flow xuyên suốt hệ thống.
     */
    private String correlationId;

    public static EventMetadata of(String eventType, String triggeredBy) {
        return EventMetadata.builder()
                .eventId(UUID.randomUUID().toString())
                .eventType(eventType)
                .occurredAt(Instant.now())
                .triggeredBy(triggeredBy)
                .build();
    }
}

