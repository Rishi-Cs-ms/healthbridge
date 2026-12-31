package com.healthbridge.healthbridge.ingestion;

import com.healthbridge.healthbridge.shared.KafkaTopics;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class Hl7KafkaProducer {

    public static final String RAW_TOPIC = KafkaTopics.RAW;

    private final KafkaTemplate<String, String> kafkaTemplate;

    public Hl7KafkaProducer(KafkaTemplate<String, String> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public void publish(String messageControlId, String rawHl7) {
        kafkaTemplate.send(RAW_TOPIC, messageControlId, rawHl7);
    }
}
