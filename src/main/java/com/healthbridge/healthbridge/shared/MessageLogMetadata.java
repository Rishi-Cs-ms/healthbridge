package com.healthbridge.healthbridge.shared;

public record MessageLogMetadata(
        String messageControlId,
        String messageType,
        String correlationId,
        String status) {
}
