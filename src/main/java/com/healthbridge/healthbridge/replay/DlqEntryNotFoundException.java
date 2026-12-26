package com.healthbridge.healthbridge.replay;

public class DlqEntryNotFoundException extends RuntimeException {

    public DlqEntryNotFoundException(String id) {
        super("DLQ entry was not found: " + id);
    }
}
