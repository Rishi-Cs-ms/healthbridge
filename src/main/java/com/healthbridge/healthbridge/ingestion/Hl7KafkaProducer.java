package com.healthbridge.healthbridge.ingestion;

import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class Hl7KafkaProducer {

    public static final String RAW_TOPIC = "hl7.raw.v2";

    private final KafkaTemplate<String, String> kafkaTemplate;

    public Hl7KafkaProducer(KafkaTemplate<String, String> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public void publish(String messageControlId, String rawHl7) {
        kafkaTemplate.send(RAW_TOPIC, messageControlId, rawHl7);
    }
}
