package com.boot.mcp.connector.api;

import lombok.Builder;

import java.time.Duration;

/**
 * Declarative metadata describing a pluggable {@link CapabilityConnector}.
 */
@Builder(toBuilder = true)
public record ConnectorMetadata(
        String id,
        String name,
        String description,
        String category,
        RiskLevel riskLevel,
        String requiredScope,
        Duration timeout,
        boolean cacheable
) {
    public enum RiskLevel {
        READ_ONLY,
        STANDARD,
        ELEVATED
    }

    public ConnectorMetadata {
        if (timeout == null || timeout.isNegative() || timeout.isZero()) {
            timeout = Duration.ofSeconds(15);
        }
        if (riskLevel == null) {
            riskLevel = RiskLevel.STANDARD;
        }
    }
}
