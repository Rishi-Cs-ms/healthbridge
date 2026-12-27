package com.healthbridge.healthbridge.replay;

import java.time.Instant;

public record MessageLineageRecord(
        String messageControlId,
        String ledgerStatus,
        Instant receivedAt,
        DlqSummary dlq) {

    public record DlqSummary(
            String status,
            String errorCode,
            Instant failedAt,
            Instant replayedAt) {
    }
}
