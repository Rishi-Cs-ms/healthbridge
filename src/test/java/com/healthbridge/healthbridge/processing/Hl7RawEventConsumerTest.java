package com.healthbridge.healthbridge.processing;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.healthbridge.healthbridge.ingestion.Hl7MessageParser;
import com.healthbridge.healthbridge.replay.DlqEvent;
import com.healthbridge.healthbridge.replay.DlqPublisher;
import com.healthbridge.healthbridge.replay.DlqRepository;
import com.healthbridge.healthbridge.replay.DlqService;
import com.healthbridge.healthbridge.replay.InMemoryDlqRepository;
import com.healthbridge.healthbridge.shared.HealthBridgeMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.internals.RecordHeader;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;

class Hl7RawEventConsumerTest {

    @Test
    void validRawEventPublishesNormalizedJsonUsingMessageControlIdAsKey() throws Exception {
        KafkaTemplate<String, String> normalizedKafka = mock(KafkaTemplate.class);
        DlqService dlqService = mock(DlqService.class);
        Hl7ToFhirMapper mapper = new Hl7ToFhirMapper(
                new Hl7MessageParser(new ca.uhn.hl7v2.parser.PipeParser()));
        Hl7RawEventConsumer consumer = new Hl7RawEventConsumer(
                mapper, normalizedKafka, dlqService,
                new HealthBridgeMetrics(new SimpleMeterRegistry()));
        String rawHl7 = readFixture("adt_a01_valid.hl7");
        ConsumerRecord<String, String> record =
                rawRecord("MSG000001", rawHl7, "corr-consumer");

        consumer.consume(record);

        org.mockito.ArgumentCaptor<String> payload =
                org.mockito.ArgumentCaptor.forClass(String.class);
        verify(normalizedKafka).send(
                eq("hl7.normalized.fhir"), eq("MSG000001"), payload.capture());
        assertTrue(payload.getValue().contains("\"eventType\":\"ADT^A01\""));
        assertTrue(payload.getValue().contains("\"correlationId\":\"corr-consumer\""));
        verifyNoInteractions(dlqService);
    }

    @Test
    void malformedRawEventIsQuarantinedAndPublishedToDlqWithoutThrowing() throws Exception {
        KafkaTemplate<String, String> normalizedKafka = mock(KafkaTemplate.class);
        KafkaTemplate<String, String> dlqKafka = mock(KafkaTemplate.class);
        DlqRepository dlqRepository = new InMemoryDlqRepository();
        DlqService dlqService = new DlqService(
                dlqRepository,
                new DlqPublisher(dlqKafka),
                new HealthBridgeMetrics(new SimpleMeterRegistry()));
        Hl7ToFhirMapper mapper = new Hl7ToFhirMapper(
                new Hl7MessageParser(new ca.uhn.hl7v2.parser.PipeParser()));
        Hl7RawEventConsumer consumer = new Hl7RawEventConsumer(
                mapper, normalizedKafka, dlqService,
                new HealthBridgeMetrics(new SimpleMeterRegistry()));
        String rawHl7 = readFixture("malformed_missing_msh.hl7");
        Instant before = Instant.now();

        assertDoesNotThrow(() ->
                consumer.consume(rawRecord("BAD-MSG-1", rawHl7, "corr-malformed")));

        Instant after = Instant.now();
        verifyNoInteractions(normalizedKafka);
        org.mockito.ArgumentCaptor<String> payload =
                org.mockito.ArgumentCaptor.forClass(String.class);
        verify(dlqKafka).send(eq("hl7.dlq.v2"), eq("BAD-MSG-1"), payload.capture());
        assertTrue(payload.getValue().contains("\"errorCode\":\"HL7_UNMAPPABLE\""));
        assertTrue(payload.getValue().contains("\"reason\":\"HL7 message could not be parsed or mapped\""));
        assertTrue(payload.getValue().contains("\"correlationId\":\"corr-malformed\""));
        assertTrue(payload.getValue().contains("\"failedAt\":\""));

        List<DlqEvent> quarantined = dlqRepository.findAll();
        assertEquals(1, quarantined.size());
        assertEquals("BAD-MSG-1", quarantined.getFirst().messageControlId());
        assertEquals(rawHl7, quarantined.getFirst().rawPayload());
        assertEquals("corr-malformed", quarantined.getFirst().correlationId());
        assertNotNull(quarantined.getFirst().failedAt());
        assertTrue(quarantined.getFirst().failedAt().toString().endsWith("Z"));
        assertTrue(payload.getValue().contains(
                "\"failedAt\":\"" + quarantined.getFirst().failedAt() + "\""));
        assertFalse(quarantined.getFirst().failedAt().isBefore(before));
        assertFalse(quarantined.getFirst().failedAt().isAfter(after));
    }

    private static ConsumerRecord<String, String> rawRecord(
            String key, String value, String correlationId) {
        ConsumerRecord<String, String> record = new ConsumerRecord<>("hl7.raw.v2", 0, 0L, key, value);
        record.headers().add(new RecordHeader(
                "correlationId", correlationId.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        return record;
    }

    private static String readFixture(String name) throws Exception {
        return Files.readString(Path.of("tests", "fixtures", "hl7", name))
                .replace("\r\n", "\r")
                .replace("\n", "\r");
    }
}
