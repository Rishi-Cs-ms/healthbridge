package com.healthbridge.healthbridge.ingestion;

import ca.uhn.hl7v2.HL7Exception;
import ca.uhn.hl7v2.model.Message;
import ca.uhn.hl7v2.util.Terser;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class Hl7AcknowledgementBuilder {

    private static final DateTimeFormatter HL7_TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(ZoneOffset.UTC);

    private final Hl7MessageParser messageParser;

    public Hl7AcknowledgementBuilder(Hl7MessageParser messageParser) {
        this.messageParser = messageParser;
    }

    public String buildAcknowledgement(String rawHl7) throws HL7Exception, IOException {
        ParsedHl7Message parsedMessage;
        try {
            parsedMessage = messageParser.parse(rawHl7);
        } catch (HL7Exception exception) {
            return buildErrorAcknowledgement();
        }

        Message acknowledgement = parsedMessage.message().generateACK();
        new Terser(acknowledgement).set("/MSH-7", HL7_TIMESTAMP.format(Instant.now()));
        return messageParser.encode(acknowledgement);
    }

    private String buildErrorAcknowledgement() {
        String messageControlId = UUID.randomUUID().toString();
        String timestamp = HL7_TIMESTAMP.format(Instant.now());
        return "MSH|^~\\&|HEALTHBRIDGE|HEALTHBRIDGE|UNKNOWN|UNKNOWN|"
                + timestamp + "||ACK|" + messageControlId + "|P|2.5\r"
                + "MSA|AE||Malformed HL7 message\r";
    }
}
