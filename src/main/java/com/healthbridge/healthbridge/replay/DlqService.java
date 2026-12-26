package com.healthbridge.healthbridge.replay;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;

@Service
public class DlqService {

    private final DlqRepository dlqRepository;
    private final DlqPublisher dlqPublisher;
    private final Set<String> replayedMessageControlIds = ConcurrentHashMap.newKeySet();

    public DlqService(DlqRepository dlqRepository, DlqPublisher dlqPublisher) {
        this.dlqRepository = dlqRepository;
        this.dlqPublisher = dlqPublisher;
    }

    public DlqEvent quarantine(
            String messageControlId,
            String rawPayload,
            String correlationId,
            String errorCode,
            String reason) {
        DlqEvent event = new DlqEvent(
                messageControlId,
                errorCode,
                reason,
                correlationId,
                Instant.now(),
                rawPayload);
        dlqRepository.save(event);
        dlqPublisher.publish(event);
        return event;
    }

    public List<DlqEntry> list() {
        return dlqRepository.findAll().stream()
                .map(event -> new DlqEntry(
                        event.messageControlId(),
                        event,
                        replayedMessageControlIds.contains(event.messageControlId())))
                .toList();
    }

    public synchronized void replay(String id) {
        DlqEvent event = dlqRepository.findAll().stream()
                .filter(candidate -> candidate.messageControlId().equals(id))
                .findFirst()
                .orElseThrow(() -> new DlqEntryNotFoundException(id));
        if (replayedMessageControlIds.contains(id)) {
            throw new DlqReplayConflictException(id);
        }

        dlqPublisher.publishForReplay(event);
        replayedMessageControlIds.add(id);
    }
}
