package com.healthbridge.healthbridge.shared;

import static org.junit.jupiter.api.Assertions.assertFalse;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class PhiLogSanitizerTest {

    @Test
    void logSummaryContainsOnlySafeMetadataAndNoHl7OrPatientDetails() throws Exception {
        String rawHl7 = Files.readString(Path.of(
                "tests", "fixtures", "hl7", "adt_a01_valid.hl7"));
        String summary = new PhiLogSanitizer().toLogSummary(
                new MessageLogMetadata("MSG000001", "ADT^A01", "correlation-001", "ACCEPTED"));

        assertFalse(summary.contains(rawHl7));
        assertFalse(summary.contains("MSH|"));
        assertFalse(summary.contains("PID|"));
        assertFalse(summary.contains("SAMPLE^PATIENT"));
        assertFalse(summary.contains("MRN000001"));
        assertFalse(summary.contains("19800101"));
    }
}
