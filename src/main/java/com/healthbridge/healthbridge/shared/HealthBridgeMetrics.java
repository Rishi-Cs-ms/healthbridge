package com.healthbridge.healthbridge.shared;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import org.springframework.stereotype.Component;

@Component
public class HealthBridgeMetrics {

    private final MeterRegistry meterRegistry;

    public HealthBridgeMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    public void recordIngested(String messageType, String outcome) {
        meterRegistry.counter(
                "healthbridge.hl7.ingested.total",
                "messageType", safeTag(messageType),
                "outcome", safeTag(outcome))
                .increment();
    }

    public void recordDlq(String errorCode) {
        meterRegistry.counter(
                "healthbridge.hl7.dlq.total",
                "errorCode", safeTag(errorCode))
                .increment();
    }

    public void recordProcessingDuration(Duration duration) {
        Timer.builder("healthbridge.hl7.processing.duration")
                .register(meterRegistry)
                .record(duration);
    }

    private static String safeTag(String value) {
        return value == null || value.isBlank() ? "UNKNOWN" : value;
    }
}
