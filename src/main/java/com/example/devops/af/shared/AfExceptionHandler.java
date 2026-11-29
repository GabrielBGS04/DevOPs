package com.example.devops.af.shared;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;
import java.util.UUID;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackages = "com.example.devops.af")
public class AfExceptionHandler {

    private static final MediaType PROBLEM_JSON = MediaType.valueOf("application/problem+json");

    @ExceptionHandler(AfApiException.class)
    public ResponseEntity<ProblemResponse> handleAfException(AfApiException ex, HttpServletRequest request) {
        String requestId = resolveRequestId(request);
        List<ProblemResponse.Violation> violations = ex.getViolations().isEmpty() ? null : ex.getViolations();
        ProblemResponse body = new ProblemResponse(ex.getStatus(), ex.getCode(), ex.getMessage(), requestId, violations);
        return ResponseEntity.status(ex.getStatus())
                .contentType(PROBLEM_JSON)
                .header("X-Request-Id", requestId)
                .body(body);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemResponse> handleMalformedJson(HttpServletRequest request) {
        String requestId = resolveRequestId(request);
        ProblemResponse body = new ProblemResponse(400, "JSON_INVALIDO", "Corpo JSON inválido", requestId, null);
        return ResponseEntity.status(400)
                .contentType(PROBLEM_JSON)
                .header("X-Request-Id", requestId)
                .body(body);
    }

    public static String resolveRequestId(HttpServletRequest request) {
        String header = request.getHeader("X-Request-Id");
        return (header == null || header.isBlank()) ? UUID.randomUUID().toString().replace("-", "") : header.trim();
    }
}