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
        String promptMessage,
        Instant createdAt,
        Instant expiresAt
) {
    public ToolCallApprovalRequest {
        if ((promptMessage == null || promptMessage.isBlank()) && toolName != null && !toolName.isBlank()) {
            promptMessage = "Do you want to execute the tool '%s'?".formatted(toolName);
        }
    }
}
