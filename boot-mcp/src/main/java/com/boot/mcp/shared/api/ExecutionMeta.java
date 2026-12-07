package com.boot.mcp.shared.api;

import lombok.Builder;

import java.time.Instant;

/**
 * Execution metadata attached to every MCP envelope for observability and diagnostics.
 */
@Builder(toBuilder = true)
public record ExecutionMeta(
        String traceId,
        String connectorId,
        long durationMs,
        boolean cached,
        Instant timestamp
) {
    public ExecutionMeta {
        traceId = traceId != null ? traceId : "";
        connectorId = connectorId != null ? connectorId : "unknown";
        durationMs = Math.max(0L, durationMs);
        if (timestamp == null) {
            timestamp = Instant.now();
        }
    }

    public static ExecutionMeta of(String traceId, String connectorId, long durationMs, boolean cached) {
        return ExecutionMeta.builder()
                .traceId(traceId)
                .connectorId(connectorId)
                .durationMs(durationMs)
                .cached(cached)
                .timestamp(Instant.now())
                .build();
    }
}
