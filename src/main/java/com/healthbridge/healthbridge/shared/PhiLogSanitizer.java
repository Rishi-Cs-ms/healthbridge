package com.healthbridge.healthbridge.shared;

import org.springframework.stereotype.Component;

@Component
public class PhiLogSanitizer {

    public String toLogSummary(MessageLogMetadata metadata) {
        return "messageControlId=%s messageType=%s correlationId=%s status=%s".formatted(
                metadata.messageControlId(),
                metadata.messageType(),
                metadata.correlationId(),
                metadata.status());
    }
}
