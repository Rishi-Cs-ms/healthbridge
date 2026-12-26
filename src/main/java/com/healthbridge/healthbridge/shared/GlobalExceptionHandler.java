package com.healthbridge.healthbridge.shared;

import com.healthbridge.healthbridge.ingestion.MalformedHl7RequestException;
import com.healthbridge.healthbridge.replay.DlqEntryNotFoundException;
import com.healthbridge.healthbridge.replay.DlqReplayConflictException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(MalformedHl7RequestException.class)
    public ResponseEntity<ProblemDetail> handleMalformedHl7(MalformedHl7RequestException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Request contains malformed HL7");
        problem.setTitle("Malformed HL7 message");
        problem.setProperty("acknowledgement", exception.acknowledgement());
        return ResponseEntity.badRequest().body(problem);
    }

    @ExceptionHandler(DlqReplayConflictException.class)
    public ResponseEntity<ProblemDetail> handleDlqReplayConflict(DlqReplayConflictException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT, "DLQ entry has already been replayed");
        problem.setTitle("DLQ replay conflict");
        return ResponseEntity.status(HttpStatus.CONFLICT).body(problem);
    }

    @ExceptionHandler(DlqEntryNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleDlqEntryNotFound(DlqEntryNotFoundException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.NOT_FOUND, "DLQ entry was not found");
        problem.setTitle("DLQ entry not found");
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(problem);
    }
}
