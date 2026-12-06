package com.boot.agent.guardrail.api;

import lombok.Builder;

import java.util.Collections;
import java.util.List;

/**
 * Outcome of a guardrail evaluation cycle.
 */
@Builder
public record GuardrailResult(
        boolean valid,
        List<GuardrailViolation> violations,
        String sanitizedText
) {
    public static GuardrailResult success(String text) {
        return GuardrailResult.builder()
                .valid(true)
                .violations(Collections.emptyList())
                .sanitizedText(text)
                .build();
    }

    public static GuardrailResult failure(List<GuardrailViolation> violations, String fallbackText) {
        return GuardrailResult.builder()
                .valid(false)
                .violations(violations != null ? List.copyOf(violations) : List.of())
                .sanitizedText(fallbackText)
                .build();
    }

    public String firstViolationMessage() {
        return violations.isEmpty() ? "" : violations.getFirst().message();
    }
}
