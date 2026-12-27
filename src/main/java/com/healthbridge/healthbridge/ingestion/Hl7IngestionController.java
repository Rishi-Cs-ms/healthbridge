package com.healthbridge.healthbridge.ingestion;

import ca.uhn.hl7v2.HL7Exception;
import com.healthbridge.healthbridge.ledger.MessageLedgerResult;
import com.healthbridge.healthbridge.ledger.MessageLedgerService;
import com.healthbridge.healthbridge.shared.HealthBridgeMetrics;
import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/hl7")
public class Hl7IngestionController {

    private static final MediaType HL7_MEDIA_TYPE = MediaType.parseMediaType("application/hl7-v2");

    private final Hl7MessageParser messageParser;
    private final Hl7AcknowledgementBuilder acknowledgementBuilder;
    private final MessageLedgerService ledgerService;
    private final Hl7KafkaProducer kafkaProducer;
    private final HealthBridgeMetrics metrics;

    public Hl7IngestionController(
            Hl7MessageParser messageParser,
            Hl7AcknowledgementBuilder acknowledgementBuilder,
            MessageLedgerService ledgerService,
            Hl7KafkaProducer kafkaProducer,
            HealthBridgeMetrics metrics) {
        this.messageParser = messageParser;
        this.acknowledgementBuilder = acknowledgementBuilder;
        this.ledgerService = ledgerService;
        this.kafkaProducer = kafkaProducer;
        this.metrics = metrics;
    }

    @PostMapping(consumes = {MediaType.TEXT_PLAIN_VALUE, "application/hl7-v2"})
    public ResponseEntity<String> ingest(@RequestBody String rawHl7) throws IOException, HL7Exception {
        ParsedHl7Message parsedMessage;
        try {
            parsedMessage = messageParser.parse(rawHl7);
        } catch (HL7Exception exception) {
            MDC.put("messageControlId", "UNKNOWN");
            MDC.put("messageType", "UNKNOWN");
            MDC.put("status", "REJECTED");
            metrics.recordIngested("UNKNOWN", "rejected");
            String acknowledgement = acknowledgementBuilder.buildAcknowledgement(rawHl7);
            throw new MalformedHl7RequestException(acknowledgement, exception);
        }

        MessageLedgerResult result = ledgerService.record(
                parsedMessage.sendingFacility(), parsedMessage.messageControlId());
        String acknowledgement = acknowledgementBuilder.buildAcknowledgement(rawHl7);
        if (result == MessageLedgerResult.DUPLICATE) {
            MDC.put("messageControlId", parsedMessage.messageControlId());
            MDC.put("messageType", parsedMessage.messageType());
            MDC.put("status", "DUPLICATE");
            metrics.recordIngested(parsedMessage.messageType(), "duplicate");
            return ResponseEntity.ok()
                    .contentType(HL7_MEDIA_TYPE)
                    .body(acknowledgement);
        }

        MDC.put("messageControlId", parsedMessage.messageControlId());
        MDC.put("messageType", parsedMessage.messageType());
        MDC.put("status", "ACCEPTED");
        metrics.recordIngested(parsedMessage.messageType(), "accepted");
        kafkaProducer.publish(parsedMessage.messageControlId(), rawHl7);
        return ResponseEntity.accepted()
                .contentType(HL7_MEDIA_TYPE)
                .body(acknowledgement);
    }
}
