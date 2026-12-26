package com.healthbridge.healthbridge.ledger;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

@Entity
@Table(name = "hl7_message_ledger",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_hl7_message_ledger_facility_control",
                columnNames = {"sending_facility", "message_control_id"}))
public class Hl7MessageLedgerEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sending_facility", nullable = false, length = 255)
    private String sendingFacility;

    @Column(name = "message_control_id", nullable = false, length = 255)
    private String messageControlId;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    protected Hl7MessageLedgerEntry() {
    }

    Hl7MessageLedgerEntry(String sendingFacility, String messageControlId, Instant receivedAt) {
        this.sendingFacility = sendingFacility;
        this.messageControlId = messageControlId;
        this.receivedAt = receivedAt;
    }

    public Long getId() {
        return id;
    }

    public String getSendingFacility() {
        return sendingFacility;
    }

    public String getMessageControlId() {
        return messageControlId;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }
}
