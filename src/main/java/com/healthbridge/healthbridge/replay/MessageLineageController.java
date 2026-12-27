package com.healthbridge.healthbridge.replay;

import com.healthbridge.healthbridge.ledger.Hl7MessageLedgerEntry;
import com.healthbridge.healthbridge.ledger.Hl7MessageLedgerRepository;
import java.util.Optional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/messages")
public class MessageLineageController {

    private final Hl7MessageLedgerRepository ledgerRepository;
    private final DlqEntryRepository dlqRepository;

    public MessageLineageController(
            Hl7MessageLedgerRepository ledgerRepository,
            DlqEntryRepository dlqRepository) {
        this.ledgerRepository = ledgerRepository;
        this.dlqRepository = dlqRepository;
    }

    @GetMapping("/{messageControlId}")
    public MessageLineageRecord lineage(@PathVariable String messageControlId) {
        Optional<Hl7MessageLedgerEntry> ledger =
                ledgerRepository.findByMessageControlId(messageControlId)
                        .stream()
                        .findFirst();

        String ledgerStatus = ledger.isPresent() ? "PRESENT" : "NOT_FOUND";
        java.time.Instant receivedAt = ledger.map(Hl7MessageLedgerEntry::getReceivedAt).orElse(null);
        Optional<DlqEntryEntity> quarantine =
                dlqRepository.findFirstByMessageControlIdOrderByFailedAtDesc(messageControlId);
        MessageLineageRecord.DlqSummary dlq = quarantine
                .map(entry -> new MessageLineageRecord.DlqSummary(
                        entry.getStatus().name(),
                        entry.getErrorCode(),
                        entry.getFailedAt(),
                        entry.getReplayedAt()))
                .orElse(null);
        return new MessageLineageRecord(messageControlId, ledgerStatus, receivedAt, dlq);
    }
}
