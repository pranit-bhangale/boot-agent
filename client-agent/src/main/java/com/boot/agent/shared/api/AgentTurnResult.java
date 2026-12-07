package com.boot.agent.shared.api;

import lombok.Builder;

import java.time.Instant;
import java.util.List;

/**
 * Structured summary of a completed or paused agent turn.
 */
@Builder(toBuilder = true)
public record AgentTurnResult(
        String conversationId,
        String content,
        boolean blockedByGuardrail,
        boolean abortedByHuman,
        List<ToolExecutionSummary> toolExecutions,
        long durationMs,
        Instant timestamp
) {
    public AgentTurnResult {
        toolExecutions = toolExecutions != null ? List.copyOf(toolExecutions) : List.of();
        if (timestamp == null) {
            timestamp = Instant.now();
        }
    }

    @Builder
    public record ToolExecutionSummary(
            String toolCallId,
            String toolName,
            boolean approved,
            String decisionNote
    ) {
    }
}
