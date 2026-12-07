package com.boot.mcp.resource.api;

import lombok.Builder;

import java.time.Instant;

/**
 * Modulith domain event published whenever an MCP resource is read.
 */
@Builder
public record ResourceAccessEvent(
        String uri,
        String callerSubject,
        String status,
        long durationMs,
        Instant timestamp
) {
    public ResourceAccessEvent {
        if (timestamp == null) {
            timestamp = Instant.now();
        }
    }

    public static ResourceAccessEvent of(String uri, String callerSubject, String status, long durationMs) {
        return ResourceAccessEvent.builder()
                .uri(uri)
                .callerSubject(callerSubject)
                .status(status)
                .durationMs(durationMs)
                .timestamp(Instant.now())
                .build();
    }
}
