package com.boot.mcp.connector.api;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Validated configuration properties governing generic connector execution, caching, and rate limiting.
 */
@Validated
@ConfigurationProperties(prefix = "boot.mcp.connectors")
public record ConnectorProperties(
        @DefaultValue("15s") Duration defaultTimeout,
        @DefaultValue("60s") Duration cacheTtl,
        @Min(1) @DefaultValue("60") int rateLimitMaxRequests,
        @DefaultValue("60s") Duration rateLimitWindow
) {
    public ConnectorProperties {
        if (defaultTimeout == null || defaultTimeout.isNegative() || defaultTimeout.isZero()) {
            defaultTimeout = Duration.ofSeconds(15);
        }
        if (cacheTtl == null || cacheTtl.isNegative()) {
            cacheTtl = Duration.ofSeconds(60);
        }
        if (rateLimitMaxRequests <= 0) {
            rateLimitMaxRequests = 60;
        }
        if (rateLimitWindow == null || rateLimitWindow.isNegative() || rateLimitWindow.isZero()) {
            rateLimitWindow = Duration.ofSeconds(60);
        }
    }
}
