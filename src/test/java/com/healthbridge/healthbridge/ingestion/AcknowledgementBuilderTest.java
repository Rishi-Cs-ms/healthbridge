package com.healthbridge.healthbridge.ingestion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ca.uhn.hl7v2.model.Message;
import ca.uhn.hl7v2.parser.PipeParser;
import ca.uhn.hl7v2.util.Terser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import org.junit.jupiter.api.Test;

class AcknowledgementBuilderTest {

    private final Hl7MessageParser messageParser = new Hl7MessageParser(new PipeParser());
    private final Hl7AcknowledgementBuilder acknowledgementBuilder =
            new Hl7AcknowledgementBuilder(messageParser);

    @Test
    void buildsAcceptAckEchoingControlIdForValidMessage() throws Exception {
        Instant before = Instant.now().minusSeconds(1);
        String acknowledgement = acknowledgementBuilder.buildAcknowledgement(
                readFixture("adt_a01_valid.hl7"));
        Terser terser = new Terser(new PipeParser().parse(acknowledgement));
        Instant timestamp = LocalDateTime.parse(
                        terser.get("/MSH-7"),
                        DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                .toInstant(ZoneOffset.UTC);

        assertEquals("AA", terser.get("/MSA-1"));
        assertEquals("MSG000001", terser.get("/MSA-2"));
        assertFalse(timestamp.isBefore(before));
        assertFalse(timestamp.isAfter(Instant.now().plusSeconds(1)));
    }

    @Test
    void buildsErrorOrRejectNakForMessageMissingMsh() throws Exception {
        String acknowledgement = acknowledgementBuilder.buildAcknowledgement(
                readFixture("malformed_missing_msh.hl7"));
        Message response = new PipeParser().parse(acknowledgement);
        String acknowledgementCode = new Terser(response).get("/MSA-1");

        assertTrue(acknowledgementCode.equals("AE") || acknowledgementCode.equals("AR"));
        assertTrue(!acknowledgementCode.equals("AA"));
    }

    private static String readFixture(String name) throws Exception {
        return Files.readString(Path.of("tests", "fixtures", "hl7", name))
                .replace("\r\n", "\r")
                .replace("\n", "\r");
    }
}
