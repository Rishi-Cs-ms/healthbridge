package com.healthbridge.healthbridge.ledger;

import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MessageLedgerService {

    private final Hl7MessageLedgerRepository ledgerRepository;

    public MessageLedgerService(Hl7MessageLedgerRepository ledgerRepository) {
        this.ledgerRepository = ledgerRepository;
    }

    @Transactional
    public MessageLedgerResult record(String sendingFacility, String messageControlId) {
        if (sendingFacility == null || sendingFacility.isBlank()) {
            throw new IllegalArgumentException("sendingFacility must not be blank");
        }
        if (messageControlId == null || messageControlId.isBlank()) {
            throw new IllegalArgumentException("messageControlId must not be blank");
        }

        if (ledgerRepository.existsBySendingFacilityAndMessageControlId(
                sendingFacility, messageControlId)) {
            return MessageLedgerResult.DUPLICATE;
        }

        ledgerRepository.saveAndFlush(
                new Hl7MessageLedgerEntry(sendingFacility, messageControlId, Instant.now()));
        return MessageLedgerResult.NEW;
    }
}
