package com.healthbridge.healthbridge.shared;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
@Profile("aws")
public class AwsKafkaTopicConfiguration {

    private static final int PARTITIONS = 3;
    private static final short REPLICATION_FACTOR = 2;

    @Bean
    NewTopic rawHl7Topic() {
        return topic(KafkaTopics.RAW);
    }

    @Bean
    NewTopic normalizedHl7Topic() {
        return topic(KafkaTopics.NORMALIZED);
    }

    @Bean
    NewTopic dlqHl7Topic() {
        return topic(KafkaTopics.DLQ);
    }

    private static NewTopic topic(String name) {
        return TopicBuilder.name(name)
                .partitions(PARTITIONS)
                .replicas(REPLICATION_FACTOR)
                .build();
    }
}
