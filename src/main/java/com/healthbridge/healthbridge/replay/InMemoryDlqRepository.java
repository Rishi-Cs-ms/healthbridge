package com.healthbridge.healthbridge.replay;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.stereotype.Repository;

@Repository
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
}
