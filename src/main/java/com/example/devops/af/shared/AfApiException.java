package com.example.devops.af.shared;

import java.util.List;

public class AfApiException extends RuntimeException {
    private final int status;
    private final String code;
    private final List<ProblemResponse.Violation> violations;

    public AfApiException(int status, String code, String title, List<ProblemResponse.Violation> violations) {
        super(title);
        this.status = status;
        this.code = code;
        this.violations = violations;
    }

    public AfApiException(int status, String code, String title) {
        this(status, code, title, List.of());
    }

    public int getStatus() { return status; }
    public String getCode() { return code; }
    public List<ProblemResponse.Violation> getViolations() { return violations; }
}