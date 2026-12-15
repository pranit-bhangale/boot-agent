package com.boot.agent.hitl.api;

import lombok.Builder;

import java.time.Instant;

/**
 * Details presented to the human operator or chat user when approving or denying a tool call.
 */
@Builder(toBuilder = true)
public record ToolCallApprovalRequest(
        String toolCallId,
        String conversationId,
        String toolName,
        String argumentsJson,
        String riskTier,
        String source,
        Instant createdAt,
        Instant expiresAt
) {
}
