package com.boot.mcp.tool.api;

import lombok.Builder;

import java.time.Instant;

/**
 * Modulith domain event published whenever an MCP tool executes or is denied.
 */
@Builder
public record ToolExecutionEvent(
        String toolName,
        String connectorId,
        String callerSubject,
        String status,
        long durationMs,
        Instant timestamp
) {
    public ToolExecutionEvent {
        if (timestamp == null) {
            timestamp = Instant.now();
        }
    }

    public static ToolExecutionEvent of(
            String toolName,
            String connectorId,
            String callerSubject,
            String status,
            long durationMs
    ) {
        return ToolExecutionEvent.builder()
                .toolName(toolName)
                .connectorId(connectorId)
                .callerSubject(callerSubject)
                .status(status)
                .durationMs(durationMs)
                .timestamp(Instant.now())
                .build();
    }
}
