package com.healthbridge.healthbridge.shared;

public final class KafkaTopics {

    public static final String RAW = "hl7.raw.v2";
    public static final String NORMALIZED = "hl7.normalized.fhir";
    public static final String DLQ = "hl7.dlq.v2";

    private KafkaTopics() {
    }
}
