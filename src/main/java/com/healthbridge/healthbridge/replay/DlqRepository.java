package com.healthbridge.healthbridge.replay;

import java.util.List;

public interface DlqRepository {

    void save(DlqEvent event);

    List<DlqEvent> findAll();
}
