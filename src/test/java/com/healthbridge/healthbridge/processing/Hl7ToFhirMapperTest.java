package com.healthbridge.healthbridge.processing;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.healthbridge.healthbridge.ingestion.Hl7MessageParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class Hl7ToFhirMapperTest {

    private final Hl7ToFhirMapper mapper =
            new Hl7ToFhirMapper(new Hl7MessageParser(new ca.uhn.hl7v2.parser.PipeParser()));

    @Test
    void mapsAdtA01ToStructuredNormalizedEventJsonWithoutRawSegments() throws Exception {
        String rawHl7 = readFixture("adt_a01_valid.hl7");
        Instant before = Instant.now();

        NormalizedClinicalEvent event = mapper.map(rawHl7, "corr-adt");
        String json = event.toJson();

        assertTrue(json.contains("\"eventType\":\"ADT^A01\""));
        assertTrue(json.contains("\"messageControlId\":\"MSG000001\""));
        assertTrue(json.contains("\"sendingFacility\":\"TEST\""));
        assertTrue(json.contains("\"correlationId\":\"corr-adt\""));
        assertTrue(json.contains("\"processedAt\":\""));
        assertTrue(json.contains("\"patient\":{\"identifier\":\"MRN000001\""));
        assertTrue(json.contains("\"familyName\":\"SAMPLE\""));
        assertTrue(json.contains("\"givenName\":\"PATIENT\""));
        assertTrue(json.contains("\"birthDate\":\"1980-01-01\""));
        assertTrue(json.contains("\"encounter\":{\"classCode\":\"I\""));
        assertTrue(json.contains("\"location\":\"WARD^101^1\""));
        assertTrue(event.processedAt().toString().endsWith("Z"));
        assertFalse(event.processedAt().isBefore(before));
        assertFalse(json.contains("MSH|"));
        assertFalse(json.contains("PID|"));
        assertFalse(json.contains(rawHl7));
    }

    @Test
    void mapsOruR01ToObservationSummary() throws Exception {
        NormalizedClinicalEvent event = mapper.map(
                readFixture("oru_r01_valid.hl7"), "corr-oru");

        String json = event.toJson();
        assertTrue(json.contains("\"eventType\":\"ORU^R01\""));
        assertTrue(json.contains("\"messageControlId\":\"MSG000002\""));
        assertTrue(json.contains("\"correlationId\":\"corr-oru\""));
        assertTrue(json.contains("\"observations\":[{\"code\":\"TEST-RESULT\""));
        assertTrue(json.contains("\"value\":\"SAMPLE-RESULT\""));
        assertTrue(json.contains("\"status\":\"F\""));
    }

    private static String readFixture(String name) throws Exception {
        return Files.readString(Path.of("tests", "fixtures", "hl7", name))
                .replace("\r\n", "\r")
                .replace("\n", "\r");
    }
}
