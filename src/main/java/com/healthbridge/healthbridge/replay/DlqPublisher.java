package com.healthbridge.healthbridge.replay;

import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class DlqPublisher {

    public static final String TOPIC = "hl7.dlq.v2";
    public static final String RAW_TOPIC = "hl7.raw.v2";

    private final KafkaTemplate<String, String> kafkaTemplate;

    public DlqPublisher(KafkaTemplate<String, String> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public void publish(DlqEvent event) {
        kafkaTemplate.send(TOPIC, event.messageControlId(), event.toJson());
    }

    public void publishForReplay(DlqEvent event) {
        kafkaTemplate.send(RAW_TOPIC, event.messageControlId(), event.rawPayload());
    }
}
