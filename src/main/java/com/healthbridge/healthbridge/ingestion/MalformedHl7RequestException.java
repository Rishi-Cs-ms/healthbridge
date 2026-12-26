package com.healthbridge.healthbridge.ingestion;

public class MalformedHl7RequestException extends RuntimeException {

    private final String acknowledgement;

    public MalformedHl7RequestException(String acknowledgement, Throwable cause) {
        super("Malformed HL7 request", cause);
        this.acknowledgement = acknowledgement;
    }

    public String acknowledgement() {
        return acknowledgement;
    }
}
