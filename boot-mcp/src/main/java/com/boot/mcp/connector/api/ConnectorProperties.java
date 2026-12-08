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
        @Min(1) @DefaultValue("500") int cacheMaxEntries,
        @Min(1) @DefaultValue("60") int rateLimitMaxRequests,
        @DefaultValue("60s") Duration rateLimitWindow,
        @Min(1) @DefaultValue("5000") int rateLimitMaxBuckets
) {
}
