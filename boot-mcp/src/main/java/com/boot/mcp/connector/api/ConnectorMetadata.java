package com.boot.mcp.connector.api;

import lombok.Builder;

import java.time.Duration;

/**
 * Declarative operational metadata describing a pluggable MCP connector.
 */
@Builder
public record ConnectorMetadata(
        String id,
        String name,
        String description,
        String category,
        Duration timeout,
        boolean cacheable
) {
    public ConnectorMetadata {
        if (timeout == null || timeout.isNegative() || timeout.isZero()) timeout = Duration.ofSeconds(15);
    }
}
