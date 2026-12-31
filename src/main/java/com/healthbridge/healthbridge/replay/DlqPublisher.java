package com.healthbridge.healthbridge.replay;

import com.healthbridge.healthbridge.shared.KafkaTopics;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class DlqPublisher {

    public static final String TOPIC = KafkaTopics.DLQ;
    public static final String RAW_TOPIC = KafkaTopics.RAW;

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
