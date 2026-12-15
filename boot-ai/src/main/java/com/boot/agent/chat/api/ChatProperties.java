package com.boot.agent.chat.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Validated configuration properties governing public chat session bounds and rate limiting.
 */
@Builder
@Validated
@ConfigurationProperties(prefix = "boot.agent.chat")
public record ChatProperties(
        @Min(1) @DefaultValue("1000") int maxSessions,
        @NotNull @DefaultValue("30m") Duration sessionTtl,
        @Min(1) @DefaultValue("30") int rateLimitMaxRequests,
        @NotNull @DefaultValue("60s") Duration rateLimitWindow,
        @Min(1) @DefaultValue("5000") int rateLimitMaxBuckets,
        @NotBlank @DefaultValue("redis") String rateLimitStore
) {
    @ConstructorBinding
    public ChatProperties {
    }
}
