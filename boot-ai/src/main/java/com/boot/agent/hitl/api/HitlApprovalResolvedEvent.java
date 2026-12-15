package com.boot.agent.hitl.api;

/**
 * Domain event published when a pending HITL approval request is resolved, denied, timed out, or aborted.
 */
public record HitlApprovalResolvedEvent(
        String conversationId,
        String toolCallId,
        String toolName,
        boolean approved,
        boolean timedOut,
        boolean aborted,
        String reason
) {
}
