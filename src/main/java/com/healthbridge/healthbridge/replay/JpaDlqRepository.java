package com.healthbridge.healthbridge.replay;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

@Repository
public class JpaDlqRepository implements DlqRepository {

    private final DlqEntryRepository repository;

    public JpaDlqRepository(DlqEntryRepository repository) {
        this.repository = repository;
    }

    @Override
    public void save(DlqEvent event) {
        repository.save(new DlqEntryEntity(
                event.messageControlId(),
                null,
                event.correlationId(),
                event.errorCode(),
                event.reason(),
                event.rawPayload(),
                DlqStatus.QUARANTINED,
                event.failedAt()));
    }

    @Override
    public List<DlqEvent> findAll() {
        return repository.findAll().stream().map(this::toEvent).toList();
    }

    @Override
    public Optional<DlqEvent> findByMessageControlId(String messageControlId) {
        return repository.findFirstByMessageControlIdOrderByFailedAtDesc(messageControlId)
                .map(this::toEvent);
    }

    @Override
    public Page<DlqEntry> findPage(DlqStatus status, Pageable pageable) {
        return repository.findByStatus(status, pageable)
                .map(entity -> new DlqEntry(
                        id(entity),
                        toEvent(entity),
                        entity.getStatus() == DlqStatus.REPLAYED));
    }

    @Override
    public void markReplayed(String messageControlId, Instant replayedAt) {
        DlqEntryEntity entity = repository
                .findFirstByMessageControlIdOrderByFailedAtDesc(messageControlId)
                .orElseThrow(() -> new DlqEntryNotFoundException(messageControlId));
        entity.markReplayed(replayedAt);
        repository.save(entity);
    }

    private DlqEvent toEvent(DlqEntryEntity entity) {
        return new DlqEvent(
                entity.getMessageControlId(),
                entity.getErrorCode(),
                entity.getErrorReason(),
                entity.getCorrelationId(),
                entity.getFailedAt(),
                entity.getRawPayload());
    }

    private String id(DlqEntryEntity entity) {
        return entity.getId() == null ? entity.getMessageControlId() : entity.getId().toString();
    }
}
