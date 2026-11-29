package com.example.devops.af.shared;

import java.util.List;

public record ProblemResponse(
        int status,
        String code,
        String title,
        String requestId,
        List<Violation> violations
) {
    public record Violation(String field, String code) { }
}