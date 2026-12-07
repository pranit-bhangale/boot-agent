package com.boot.agent.guardrail.api;

import lombok.Builder;

import java.time.Instant;

/**
 * Modulith domain event published when any guardrail phase blocks content.
 */
@Builder
public record GuardrailBlockedEvent(
        ValidationPhase phase,
        String ruleName,
        String targetDetail,
        Instant timestamp
) {
    public GuardrailBlockedEvent {
        if (timestamp == null) {
            timestamp = Instant.now();
        }
    }

    public static GuardrailBlockedEvent of(ValidationPhase phase, String ruleName, String targetDetail) {
        return GuardrailBlockedEvent.builder()
                .phase(phase)
                .ruleName(ruleName)
                .targetDetail(targetDetail)
                .timestamp(Instant.now())
                .build();
    }
}
