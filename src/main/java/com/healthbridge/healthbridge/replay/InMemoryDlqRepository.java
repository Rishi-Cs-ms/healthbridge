package com.healthbridge.healthbridge.replay;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.stereotype.Repository;

public class InMemoryDlqRepository implements DlqRepository {

    private final List<DlqEvent> events = new CopyOnWriteArrayList<>();

    @Override
    public void save(DlqEvent event) {
        events.add(event);
    }

    @Override
    public List<DlqEvent> findAll() {
        return List.copyOf(events);
    }

    @Override
    public java.util.Optional<DlqEvent> findByMessageControlId(String messageControlId) {
        return events.stream()
                .filter(event -> event.messageControlId().equals(messageControlId))
                .findFirst();
    }

    @Override
    public org.springframework.data.domain.Page<DlqEntry> findPage(
            DlqStatus status, org.springframework.data.domain.Pageable pageable) {
        return new org.springframework.data.domain.PageImpl<>(
                List.copyOf(events).stream()
                        .map(event -> new DlqEntry(
                                event.messageControlId(),
                                event,
                                status == DlqStatus.REPLAYED))
                        .toList(),
                pageable,
                events.size());
    }

    @Override
    public void markReplayed(String messageControlId, java.time.Instant replayedAt) {
    }
}
