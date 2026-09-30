package com.hotelhub.inventory.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class InventoryKafkaConfig {

    public static final String TOPIC_INVENTORY_SYNC = "hotelhub.inventory.sync";

    @Bean
    public NewTopic inventorySyncTopic() {
        return TopicBuilder.name(TOPIC_INVENTORY_SYNC)
                .partitions(3)
                .replicas(1)
                .build();
    }
}