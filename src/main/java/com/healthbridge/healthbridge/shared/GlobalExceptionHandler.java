package com.healthbridge.healthbridge.shared;

import com.healthbridge.healthbridge.ingestion.MalformedHl7RequestException;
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
}
