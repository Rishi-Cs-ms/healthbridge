package com.healthbridge.healthbridge.processing;

import ca.uhn.hl7v2.HL7Exception;
import com.healthbridge.healthbridge.replay.DlqService;
import com.healthbridge.healthbridge.shared.HealthBridgeMetrics;
import com.healthbridge.healthbridge.shared.KafkaTopics;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.MDC;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class Hl7RawEventConsumer {

    public static final String RAW_TOPIC = KafkaTopics.RAW;
    public static final String NORMALIZED_TOPIC = KafkaTopics.NORMALIZED;
    public static final String CORRELATION_ID_HEADER = "correlationId";
    private static final String UNMAPPABLE_ERROR_CODE = "HL7_UNMAPPABLE";
    private static final String UNMAPPABLE_REASON = "HL7 message could not be parsed or mapped";

    private final Hl7ToFhirMapper mapper;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final DlqService dlqService;
    private final HealthBridgeMetrics metrics;

    public Hl7RawEventConsumer(
            Hl7ToFhirMapper mapper,
            KafkaTemplate<String, String> kafkaTemplate,
            DlqService dlqService,
            HealthBridgeMetrics metrics) {
        this.mapper = mapper;
        this.kafkaTemplate = kafkaTemplate;
        this.dlqService = dlqService;
        this.metrics = metrics;
    }

    @KafkaListener(topics = RAW_TOPIC, groupId = "healthbridge-processing")
    public void consume(ConsumerRecord<String, String> record) {
        Instant startedAt = Instant.now();
        String correlationId = correlationId(record);
        try {
            NormalizedClinicalEvent event;
            try {
                if (record.value() == null || record.value().isBlank()) {
                    throw new IllegalArgumentException("HL7 payload is required");
                }
                event = mapper.map(record.value(), correlationId);
            } catch (HL7Exception | IllegalArgumentException exception) {
                MDC.put("messageControlId", record.key() == null ? "UNKNOWN" : record.key());
                MDC.put("messageType", "UNKNOWN");
                MDC.put("status", "QUARANTINED");
                dlqService.quarantine(
                        record.key(),
                        record.value(),
                        correlationId,
                        UNMAPPABLE_ERROR_CODE,
                        UNMAPPABLE_REASON);
                return;
            }
            MDC.put("messageControlId", event.messageControlId());
            MDC.put("messageType", event.eventType());
            MDC.put("status", "NORMALIZED");
            kafkaTemplate.send(NORMALIZED_TOPIC, event.messageControlId(), event.toJson());
        } finally {
            metrics.recordProcessingDuration(Duration.between(startedAt, Instant.now()));
            MDC.remove("messageControlId");
            MDC.remove("messageType");
            MDC.remove("status");
        }
    }

    private static String correlationId(ConsumerRecord<String, String> record) {
        Header header = record.headers().lastHeader(CORRELATION_ID_HEADER);
        if (header == null) {
            return UUID.randomUUID().toString();
        }
        if (header.value() == null) {
            return UUID.randomUUID().toString();
        }
        String correlationId = new String(header.value(), StandardCharsets.UTF_8);
        return correlationId.isBlank() ? UUID.randomUUID().toString() : correlationId;
    }
}
