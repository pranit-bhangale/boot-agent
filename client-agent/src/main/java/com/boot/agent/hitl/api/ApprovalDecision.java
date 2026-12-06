package com.boot.agent.hitl.api;

import lombok.Builder;

/**
 * Operator decision for a single tool invocation request.
 */
@Builder(toBuilder = true)
public record ApprovalDecision(
        boolean approved,
        boolean allowForSession,
        boolean abortTurn,
        String reason
) {
    public static ApprovalDecision allowOnce() {
        return ApprovalDecision.builder()
                .approved(true)
                .reason("Approved once by human operator.")
                .build();
    }

    public static ApprovalDecision allowSession() {
        return ApprovalDecision.builder()
                .approved(true)
                .allowForSession(true)
                .reason("Approved for current shell session.")
                .build();
    }

    public static ApprovalDecision deny(String reason) {
        return ApprovalDecision.builder()
                .approved(false)
                .reason((reason != null && !reason.isBlank()) ? reason : "Denied by human operator.")
                .build();
    }

    public static ApprovalDecision abort(String reason) {
        return ApprovalDecision.builder()
                .approved(false)
                .abortTurn(true)
                .reason((reason != null && !reason.isBlank()) ? reason : "Turn aborted by human operator.")
                .build();
    }
}
