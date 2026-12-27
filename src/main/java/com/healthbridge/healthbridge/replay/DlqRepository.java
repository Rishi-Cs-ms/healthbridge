package com.healthbridge.healthbridge.replay;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface DlqRepository {

    void save(DlqEvent event);

    List<DlqEvent> findAll();

    Optional<DlqEvent> findByMessageControlId(String messageControlId);

    Page<DlqEntry> findPage(DlqStatus status, Pageable pageable);

    void markReplayed(String messageControlId, java.time.Instant replayedAt);
}
