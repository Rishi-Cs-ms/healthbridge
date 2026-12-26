package com.healthbridge.healthbridge.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@Transactional
class LedgerDeduplicationTest {

    private final MessageLedgerService messageLedgerService;
    private final Hl7MessageLedgerRepository ledgerRepository;
    private final EntityManager entityManager;

    @Autowired
    LedgerDeduplicationTest(
            MessageLedgerService messageLedgerService,
            Hl7MessageLedgerRepository ledgerRepository,
            EntityManager entityManager) {
        this.messageLedgerService = messageLedgerService;
        this.ledgerRepository = ledgerRepository;
        this.entityManager = entityManager;
    }

    @Test
    void recordingNewMessagePersistsUtcReceivedAt() {
        Instant beforeRecording = Instant.now();

        MessageLedgerResult result = messageLedgerService.record("FACILITY-A", "MSG-001");

        Instant afterRecording = Instant.now();
        entityManager.clear();
        Hl7MessageLedgerEntry entry = ledgerRepository
                .findBySendingFacilityAndMessageControlId("FACILITY-A", "MSG-001")
                .orElseThrow();

        assertEquals(MessageLedgerResult.NEW, result);
        assertNotNull(entry.getReceivedAt());
        assertFalse(entry.getReceivedAt().isBefore(beforeRecording));
        assertFalse(entry.getReceivedAt().isAfter(afterRecording));
    }

    @Test
    void recordingSameFacilityAndControlIdAgainReturnsDuplicateWithoutInsertingAnotherRow() {
        assertEquals(MessageLedgerResult.NEW, messageLedgerService.record("FACILITY-B", "MSG-002"));

        MessageLedgerResult duplicate = messageLedgerService.record("FACILITY-B", "MSG-002");

        assertEquals(MessageLedgerResult.DUPLICATE, duplicate);
        assertEquals(1L, ledgerRepository.countBySendingFacilityAndMessageControlId("FACILITY-B", "MSG-002"));
    }

    @Test
    void recordingRejectsBlankFacilityOrControlId() {
        assertThrows(IllegalArgumentException.class,
                () -> messageLedgerService.record(" ", "MSG-003"));
        assertThrows(IllegalArgumentException.class,
                () -> messageLedgerService.record("FACILITY-C", "\t"));
    }
}
