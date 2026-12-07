package com.boot.agent.hitl.api;

import lombok.Builder;

import java.time.Instant;

/**
 * Modulith domain event published for every HITL approval or denial decision.
 */
@Builder
public record ToolApprovalAuditEvent(
        String toolCallId,
        String toolName,
        boolean approved,
        boolean allowForSession,
        String reason,
        Instant timestamp
) {
    public ToolApprovalAuditEvent {
        if (timestamp == null) {
            timestamp = Instant.now();
        }
    }

    public static ToolApprovalAuditEvent of(
            String toolCallId,
            String toolName,
            boolean approved,
            boolean allowForSession,
            String reason
    ) {
        return ToolApprovalAuditEvent.builder()
                .toolCallId(toolCallId)
                .toolName(toolName)
                .approved(approved)
                .allowForSession(allowForSession)
                .reason(reason)
                .timestamp(Instant.now())
                .build();
    }
}
