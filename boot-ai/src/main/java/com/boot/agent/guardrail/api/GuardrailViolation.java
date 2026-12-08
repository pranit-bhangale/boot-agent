package com.boot.agent.guardrail.api;

import lombok.Builder;

/**
 * Details of an individual guardrail violation.
 */
@Builder
public record GuardrailViolation(
        ValidationPhase phase,
        String ruleName,
        String matchedTarget,
        String message
) {
}
