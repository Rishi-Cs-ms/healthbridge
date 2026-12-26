package com.healthbridge.healthbridge.processing;

import ca.uhn.hl7v2.HL7Exception;
import com.healthbridge.healthbridge.replay.DlqService;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class Hl7RawEventConsumer {

    public static final String RAW_TOPIC = "hl7.raw.v2";
    public static final String NORMALIZED_TOPIC = "hl7.normalized.fhir";
    public static final String CORRELATION_ID_HEADER = "correlationId";
    private static final String UNMAPPABLE_ERROR_CODE = "HL7_UNMAPPABLE";
    private static final String UNMAPPABLE_REASON = "HL7 message could not be parsed or mapped";

    private final Hl7ToFhirMapper mapper;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final DlqService dlqService;

    public Hl7RawEventConsumer(
            Hl7ToFhirMapper mapper,
            KafkaTemplate<String, String> kafkaTemplate,
            DlqService dlqService) {
        this.mapper = mapper;
        this.kafkaTemplate = kafkaTemplate;
        this.dlqService = dlqService;
    }

    @KafkaListener(topics = RAW_TOPIC, groupId = "healthbridge-processing")
    public void consume(ConsumerRecord<String, String> record) {
        String correlationId = correlationId(record);
        NormalizedClinicalEvent event;
        try {
            if (record.value() == null || record.value().isBlank()) {
                throw new IllegalArgumentException("HL7 payload is required");
            }
            event = mapper.map(record.value(), correlationId);
        } catch (HL7Exception | IllegalArgumentException exception) {
            dlqService.quarantine(
                    record.key(),
                    record.value(),
                    correlationId,
                    UNMAPPABLE_ERROR_CODE,
                    UNMAPPABLE_REASON);
            return;
        }
        kafkaTemplate.send(NORMALIZED_TOPIC, event.messageControlId(), event.toJson());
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
