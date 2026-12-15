package com.boot.mcp.connector.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Builder;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Validated configuration properties governing generic connector execution, caching, and rate limiting.
 */
@Builder
@Validated
@ConfigurationProperties(prefix = "boot.mcp.connectors")
public record ConnectorProperties(
        @DefaultValue("60s") Duration cacheTtl,
        @Min(1) @DefaultValue("500") int cacheMaxEntries,
        @Min(1) @DefaultValue("60") int rateLimitMaxRequests,
        @DefaultValue("60s") Duration rateLimitWindow,
        @Min(1) @DefaultValue("5000") int rateLimitMaxBuckets,
        @NotBlank @DefaultValue("redis") String stateStore
) {
    @ConstructorBinding
    public ConnectorProperties {
    }

    public ConnectorProperties(
            Duration cacheTtl,
            int cacheMaxEntries,
            int rateLimitMaxRequests,
            Duration rateLimitWindow,
            int rateLimitMaxBuckets
    ) {
        this(cacheTtl, cacheMaxEntries, rateLimitMaxRequests, rateLimitWindow, rateLimitMaxBuckets, "memory");
    }
}
