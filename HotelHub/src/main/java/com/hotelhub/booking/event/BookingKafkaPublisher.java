package com.hotelhub.booking.event;

import com.hotelhub.booking.config.BookingKafkaConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
@Slf4j
public class BookingKafkaPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleBookingCreated(BookingCreatedEvent event) {
        log.info("[Kafka] Phát sự kiện BookingCreatedEvent: {}", event.getBookingCode());
        kafkaTemplate.send(BookingKafkaConfig.TOPIC_BOOKING_EVENTS, event.getBookingId().toString(), event);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleBookingCheckedIn(BookingCheckedInEvent event) {
        log.info("[Kafka] Phát sự kiện BookingCheckedInEvent: {}", event.getBookingCode());
        kafkaTemplate.send(BookingKafkaConfig.TOPIC_BOOKING_EVENTS, event.getBookingId().toString(), event);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleBookingCheckedOut(BookingCheckedOutEvent event) {
        log.info("[Kafka] Phát sự kiện BookingCheckedOutEvent: {}", event.getBookingCode());
        kafkaTemplate.send(BookingKafkaConfig.TOPIC_BOOKING_EVENTS, event.getBookingId().toString(), event);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleBookingCancelled(BookingCancelledEvent event) {
        log.info("[Kafka] Phát sự kiện BookingCancelledEvent: {}", event.getBookingCode());
        kafkaTemplate.send(BookingKafkaConfig.TOPIC_BOOKING_EVENTS, event.getBookingId().toString(), event);
    }
}