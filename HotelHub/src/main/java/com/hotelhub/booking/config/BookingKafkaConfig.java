package com.hotelhub.booking.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class BookingKafkaConfig {

    public static final String TOPIC_BOOKING_EVENTS = "hotelhub.booking.events";

    @Bean
    public NewTopic bookingEventsTopic() {
        return TopicBuilder.name(TOPIC_BOOKING_EVENTS)
                .partitions(3)
                .replicas(1)
                .build();
    }
}