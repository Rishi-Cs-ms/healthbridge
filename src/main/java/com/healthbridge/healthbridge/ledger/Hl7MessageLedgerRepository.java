package com.healthbridge.healthbridge.ledger;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface Hl7MessageLedgerRepository extends JpaRepository<Hl7MessageLedgerEntry, Long> {

    boolean existsBySendingFacilityAndMessageControlId(String sendingFacility, String messageControlId);

    Optional<Hl7MessageLedgerEntry> findBySendingFacilityAndMessageControlId(
            String sendingFacility, String messageControlId);

    long countBySendingFacilityAndMessageControlId(String sendingFacility, String messageControlId);

    Optional<Hl7MessageLedgerEntry> findByMessageControlId(String messageControlId);
}
