package com.healthbridge.healthbridge.ingestion;

import static org.junit.jupiter.api.Assertions.assertEquals;

import ca.uhn.hl7v2.parser.PipeParser;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class Hl7MessageParserTest {

    private final Hl7MessageParser messageParser = new Hl7MessageParser(new PipeParser());

    @Test
    void parsesAdtA01Metadata() throws Exception {
        ParsedHl7Message parsed = messageParser.parse(readFixture("adt_a01_valid.hl7"));

        assertEquals("MSG000001", parsed.messageControlId());
        assertEquals("ADT^A01", parsed.messageType());
        assertEquals("TEST", parsed.sendingFacility());
    }

    @Test
    void parsesOruR01Metadata() throws Exception {
        ParsedHl7Message parsed = messageParser.parse(readFixture("oru_r01_valid.hl7"));

        assertEquals("MSG000002", parsed.messageControlId());
        assertEquals("ORU^R01", parsed.messageType());
        assertEquals("TEST", parsed.sendingFacility());
    }

    private static String readFixture(String name) throws Exception {
        return Files.readString(Path.of("tests", "fixtures", "hl7", name))
                .replace("\r\n", "\r")
                .replace("\n", "\r");
    }
}
