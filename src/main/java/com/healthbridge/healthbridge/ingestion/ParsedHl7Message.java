package com.healthbridge.healthbridge.ingestion;

import ca.uhn.hl7v2.model.Message;

public record ParsedHl7Message(
        Message message,
        String messageControlId,
        String messageType,
        String sendingFacility) {
}
