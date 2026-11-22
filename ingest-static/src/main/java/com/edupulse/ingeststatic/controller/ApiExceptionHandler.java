package com.edupulse.ingeststatic.controller;

import com.edupulse.ingeststatic.ingestion.IngestException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Turns rejected ingestion requests into RFC 7807 problem details.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(IngestException.class)
    public ProblemDetail handleIngest(IngestException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
        problem.setTitle("Invalid document");
        return problem;
    }
}
