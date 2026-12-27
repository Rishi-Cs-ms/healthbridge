package com.healthbridge.healthbridge.shared;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

class HealthBridgeMetricsTest {

    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
    private final HealthBridgeMetrics metrics = new HealthBridgeMetrics(meterRegistry);

    @Test
    void ingestedCounterUsesMessageTypeAndOutcomeTags() {
        metrics.recordIngested("ADT^A01", "accepted");
        metrics.recordIngested("ADT^A01", "duplicate");
        metrics.recordIngested("ADT^A01", "rejected");

        assertEquals(1.0, meterRegistry.get("healthbridge.hl7.ingested.total")
                .tag("messageType", "ADT^A01")
                .tag("outcome", "accepted")
                .counter().count());
        assertEquals(1.0, meterRegistry.get("healthbridge.hl7.ingested.total")
                .tag("messageType", "ADT^A01")
                .tag("outcome", "duplicate")
                .counter().count());
        assertEquals(1.0, meterRegistry.get("healthbridge.hl7.ingested.total")
                .tag("messageType", "ADT^A01")
                .tag("outcome", "rejected")
                .counter().count());
    }

    @Test
    void dlqCounterUsesErrorCodeTag() {
        metrics.recordDlq("HL7_UNMAPPABLE");

        assertEquals(1.0, meterRegistry.get("healthbridge.hl7.dlq.total")
                .tag("errorCode", "HL7_UNMAPPABLE")
                .counter().count());
    }

    @Test
    void processingDurationRecordsTimer() {
        metrics.recordProcessingDuration(java.time.Duration.ofMillis(25));

        Timer timer = meterRegistry.find("healthbridge.hl7.processing.duration").timer();
        assertNotNull(timer);
        assertEquals(1, timer.count());
    }
}
