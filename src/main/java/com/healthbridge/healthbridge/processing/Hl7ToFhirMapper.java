package com.healthbridge.healthbridge.processing;

import ca.uhn.hl7v2.HL7Exception;
import ca.uhn.hl7v2.util.Terser;
import com.healthbridge.healthbridge.ingestion.Hl7MessageParser;
import com.healthbridge.healthbridge.ingestion.ParsedHl7Message;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class Hl7ToFhirMapper {

    private static final DateTimeFormatter HL7_DATE = DateTimeFormatter.BASIC_ISO_DATE;

    private final Hl7MessageParser messageParser;

    public Hl7ToFhirMapper(Hl7MessageParser messageParser) {
        this.messageParser = messageParser;
    }

    public NormalizedClinicalEvent map(String rawHl7, String correlationId) throws HL7Exception {
        ParsedHl7Message parsed = messageParser.parse(rawHl7);
        if (!parsed.messageType().equals("ADT^A01") && !parsed.messageType().equals("ORU^R01")) {
            throw new IllegalArgumentException("Unsupported HL7 message type");
        }

        Terser terser = new Terser(parsed.message());
        String patientPath = parsed.messageType().equals("ORU^R01")
                ? "/PATIENT_RESULT/PATIENT/PID-"
                : "/PID-";
        var patient = new NormalizedClinicalEvent.PatientSummary(
                terser.get(patientPath + "3-1"),
                terser.get(patientPath + "5-1"),
                terser.get(patientPath + "5-2"),
                normalizeDate(terser.get(patientPath + "7")),
                terser.get(patientPath + "8"));

        NormalizedClinicalEvent.EncounterSummary encounter = parsed.messageType().equals("ADT^A01")
                ? new NormalizedClinicalEvent.EncounterSummary(
                        terser.get("/PV1-2"),
                        composite(
                                terser.get("/PV1-3-1"),
                                terser.get("/PV1-3-2"),
                                terser.get("/PV1-3-3")))
                : null;
        List<NormalizedClinicalEvent.ObservationSummary> observations =
                parsed.messageType().equals("ORU^R01")
                        ? List.of(new NormalizedClinicalEvent.ObservationSummary(
                                terser.get("/PATIENT_RESULT/ORDER_OBSERVATION/OBSERVATION/OBX-3-1"),
                                terser.get("/PATIENT_RESULT/ORDER_OBSERVATION/OBSERVATION/OBX-5"),
                                terser.get("/PATIENT_RESULT/ORDER_OBSERVATION/OBSERVATION/OBX-11")))
                        : List.of();

        return new NormalizedClinicalEvent(
                parsed.messageType(),
                requireValue(parsed.messageControlId(), "message control ID"),
                requireValue(parsed.sendingFacility(), "sending facility"),
                requireValue(correlationId, "correlation ID"),
                Instant.now(),
                patient,
                encounter,
                observations);
    }

    private static String composite(String... components) {
        return Arrays.stream(components)
                .filter(component -> component != null && !component.isBlank())
                .collect(Collectors.joining("^"));
    }

    private static String normalizeDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (value.length() < 8) {
            throw new IllegalArgumentException("Invalid patient birth date");
        }
        try {
            return LocalDate.parse(value.substring(0, 8), HL7_DATE).toString();
        } catch (DateTimeException exception) {
            throw new IllegalArgumentException("Invalid patient birth date", exception);
        }
    }

    private static String requireValue(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing " + fieldName);
        }
        return value;
    }
}
