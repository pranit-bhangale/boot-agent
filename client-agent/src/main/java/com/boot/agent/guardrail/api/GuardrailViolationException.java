package com.boot.agent.guardrail.api;

import lombok.Getter;

import java.util.List;

/**
 * Exception thrown when strict guardrail validation fails.
 */
@Getter
public class GuardrailViolationException extends RuntimeException {

    private final ValidationPhase phase;
    private final List<GuardrailViolation> violations;

    public GuardrailViolationException(ValidationPhase phase, List<GuardrailViolation> violations, String message) {
        super(message);
        this.phase = phase;
        this.violations = violations != null ? List.copyOf(violations) : List.of();
    }
}
