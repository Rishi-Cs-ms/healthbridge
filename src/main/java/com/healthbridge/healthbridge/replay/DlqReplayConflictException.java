package com.healthbridge.healthbridge.replay;

public class DlqReplayConflictException extends RuntimeException {

    public DlqReplayConflictException(String id) {
        super("DLQ entry has already been replayed: " + id);
    }
}
