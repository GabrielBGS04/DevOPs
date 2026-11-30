package com.example.skillpath.ia;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

@RestControllerAdvice
final class AfProblems {
    private static final String REQUEST_ID = "X-Request-Id";
    private static final Pattern VALID_ID = Pattern.compile("[A-Za-z0-9._-]{1,100}");

    record Violation(String field, String code) { }
    record Problem(int status, String code, String title, String requestId, List<Violation> violations) { }

    @ExceptionHandler(ApiException.class)
    ResponseEntity<Problem> problem(ApiException ex, HttpServletRequest request) {
        return ResponseEntity.status(ex.status()).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(new Problem(ex.status(), ex.code(), ex.getMessage(), requestId(request), null));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<Problem> malformed(HttpServletRequest request) {
        return problem(new ApiException(400, "REQUISICAO_INVALIDA", "JSON ou identificador inválido"), request);
    }

    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<Problem> databaseUnavailable(HttpServletRequest request) {
        return problem(new ApiException(503, "PERSISTENCIA_INDISPONIVEL", "Persistência de decisões indisponível"), request);
    }

    static String requestId(HttpServletRequest request) {
        return (String) request.getAttribute(REQUEST_ID);
    }

    @Component
    static final class RequestIds extends OncePerRequestFilter {
        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws IOException, ServletException {
            String candidate = request.getHeader(REQUEST_ID);
            String id = candidate != null && VALID_ID.matcher(candidate).matches()
                    ? candidate : UUID.randomUUID().toString().replace("-", "");
            request.setAttribute(REQUEST_ID, id);
            response.setHeader(REQUEST_ID, id);
            chain.doFilter(request, response);
        }
    }
}
