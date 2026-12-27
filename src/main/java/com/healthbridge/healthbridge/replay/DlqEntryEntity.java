package com.healthbridge.healthbridge.replay;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "hl7_dlq_quarantine")
public class DlqEntryEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "message_control_id", nullable = false)
    private String messageControlId;

    @Column(name = "sending_facility")
    private String sendingFacility;

    @Column(name = "correlation_id", nullable = false)
    private String correlationId;

    @Column(name = "error_code", nullable = false)
    private String errorCode;

    @Column(name = "error_reason", nullable = false, length = 1000)
    private String errorReason;

    @Column(name = "raw_payload", columnDefinition = "TEXT")
    private String rawPayload;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DlqStatus status;

    @Column(name = "failed_at", nullable = false)
    private Instant failedAt;

    @Column(name = "replayed_at")
    private Instant replayedAt;

    protected DlqEntryEntity() {
    }

    DlqEntryEntity(
            String messageControlId,
            String sendingFacility,
            String correlationId,
            String errorCode,
            String errorReason,
            String rawPayload,
            DlqStatus status,
            Instant failedAt) {
        this.messageControlId = messageControlId;
        this.sendingFacility = sendingFacility;
        this.correlationId = correlationId;
        this.errorCode = errorCode;
        this.errorReason = errorReason;
        this.rawPayload = rawPayload;
        this.status = status;
        this.failedAt = failedAt;
    }

    Long getId() {
        return id;
    }

    String getMessageControlId() {
        return messageControlId;
    }

    String getSendingFacility() {
        return sendingFacility;
    }

    String getCorrelationId() {
        return correlationId;
    }

    String getErrorCode() {
        return errorCode;
    }

    String getErrorReason() {
        return errorReason;
    }

    String getRawPayload() {
        return rawPayload;
    }

    DlqStatus getStatus() {
        return status;
    }

    Instant getFailedAt() {
        return failedAt;
    }

    Instant getReplayedAt() {
        return replayedAt;
    }

    void markReplayed(Instant replayedAt) {
        this.status = DlqStatus.REPLAYED;
        this.replayedAt = replayedAt;
    }
}
