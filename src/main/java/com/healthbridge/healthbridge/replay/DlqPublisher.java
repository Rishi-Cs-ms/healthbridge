package com.healthbridge.healthbridge.replay;

import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class DlqPublisher {

    public static final String TOPIC = "hl7.dlq.v2";

    private final KafkaTemplate<String, String> kafkaTemplate;

    public DlqPublisher(KafkaTemplate<String, String> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public void publish(DlqEvent event) {
        kafkaTemplate.send(TOPIC, event.messageControlId(), event.toJson());
    }
}
