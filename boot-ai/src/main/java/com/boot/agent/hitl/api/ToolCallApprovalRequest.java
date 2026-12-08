package com.boot.agent.hitl.api;

import lombok.Builder;

/**
 * Details presented to the human operator when approving or denying a tool call.
 */
@Builder
public record ToolCallApprovalRequest(
        String toolCallId,
        String toolName,
        String argumentsJson,
        String riskTier,
        String source
) {
}
