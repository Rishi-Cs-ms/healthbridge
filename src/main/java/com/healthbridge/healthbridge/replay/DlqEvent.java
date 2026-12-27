package com.healthbridge.healthbridge.replay;

import java.time.Instant;
import com.fasterxml.jackson.annotation.JsonIgnore;

public record DlqEvent(
        String messageControlId,
        String errorCode,
        String reason,
        String correlationId,
        Instant failedAt,
        @JsonIgnore String rawPayload) {

    public String toJson() {
        return "{\"messageControlId\":" + json(messageControlId)
                + ",\"errorCode\":" + json(errorCode)
                + ",\"reason\":" + json(reason)
                + ",\"correlationId\":" + json(correlationId)
                + ",\"failedAt\":" + json(failedAt.toString())
                + ",\"rawPayload\":" + json(rawPayload)
                + "}";
    }

    private static String json(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder escaped = new StringBuilder("\"");
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            switch (character) {
                case '"' -> escaped.append("\\\"");
                case '\\' -> escaped.append("\\\\");
                case '\b' -> escaped.append("\\b");
                case '\f' -> escaped.append("\\f");
                case '\n' -> escaped.append("\\n");
                case '\r' -> escaped.append("\\r");
                case '\t' -> escaped.append("\\t");
                default -> {
                    if (character < 0x20) {
                        escaped.append("\\u%04x".formatted((int) character));
                    } else {
                        escaped.append(character);
                    }
                }
            }
        }
        return escaped.append('"').toString();
    }
}
