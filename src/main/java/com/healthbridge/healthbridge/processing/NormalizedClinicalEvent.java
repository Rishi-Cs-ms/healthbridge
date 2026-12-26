package com.healthbridge.healthbridge.processing;

import java.time.Instant;
import java.util.List;

public record NormalizedClinicalEvent(
        String eventType,
        String messageControlId,
        String sendingFacility,
        String correlationId,
        Instant processedAt,
        PatientSummary patient,
        EncounterSummary encounter,
        List<ObservationSummary> observations) {

    public NormalizedClinicalEvent {
        observations = List.copyOf(observations);
    }

    public String toJson() {
        String observationJson = observations.stream()
                .map(ObservationSummary::toJson)
                .collect(java.util.stream.Collectors.joining(",", "[", "]"));
        return "{\"eventType\":" + json(eventType)
                + ",\"messageControlId\":" + json(messageControlId)
                + ",\"sendingFacility\":" + json(sendingFacility)
                + ",\"correlationId\":" + json(correlationId)
                + ",\"processedAt\":" + json(processedAt.toString())
                + ",\"patient\":" + (patient == null ? "null" : patient.toJson())
                + ",\"encounter\":" + (encounter == null ? "null" : encounter.toJson())
                + ",\"observations\":" + observationJson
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

    public record PatientSummary(
            String identifier,
            String familyName,
            String givenName,
            String birthDate,
            String gender) {

        private String toJson() {
            return "{\"identifier\":" + json(identifier)
                    + ",\"familyName\":" + json(familyName)
                    + ",\"givenName\":" + json(givenName)
                    + ",\"birthDate\":" + json(birthDate)
                    + ",\"gender\":" + json(gender)
                    + "}";
        }
    }

    public record EncounterSummary(String classCode, String location) {

        private String toJson() {
            return "{\"classCode\":" + json(classCode)
                    + ",\"location\":" + json(location)
                    + "}";
        }
    }

    public record ObservationSummary(String code, String value, String status) {

        private String toJson() {
            return "{\"code\":" + json(code)
                    + ",\"value\":" + json(value)
                    + ",\"status\":" + json(status)
                    + "}";
        }
    }
}
