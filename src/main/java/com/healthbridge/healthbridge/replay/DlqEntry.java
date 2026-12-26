package com.healthbridge.healthbridge.replay;

public record DlqEntry(String id, DlqEvent event, boolean replayed) {
}
