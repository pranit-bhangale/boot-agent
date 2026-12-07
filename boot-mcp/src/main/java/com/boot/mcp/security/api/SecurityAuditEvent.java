package com.boot.mcp.security.api;

import lombok.Builder;

import java.time.Instant;

/**
 * Modulith domain event published on security enforcement decisions (never stores raw tokens or secrets).
 */
@Builder
public record SecurityAuditEvent(
        String subject,
        String clientId,
        String action,
        String outcome,
        String detail,
        Instant timestamp
) {
    public SecurityAuditEvent {
        if (timestamp == null) {
            timestamp = Instant.now();
        }
    }

    public static SecurityAuditEvent of(String subject, String clientId, String action, String outcome, String detail) {
        return SecurityAuditEvent.builder()
                .subject(subject)
                .clientId(clientId)
                .action(action)
                .outcome(outcome)
                .detail(detail)
                .timestamp(Instant.now())
                .build();
    }
}
