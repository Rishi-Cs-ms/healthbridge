package com.healthbridge.healthbridge.replay;

import java.time.Instant;
import org.springframework.stereotype.Service;

@Service
public class DlqService {

    private final DlqRepository dlqRepository;
    private final DlqPublisher dlqPublisher;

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
}
