package com.boot.analytics.shared.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Builder;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Validated configuration properties for Kafka ingestion and ClickHouse persistence.
 */
@Builder
@Validated
@ConfigurationProperties(prefix = "boot.analytics")
public record AnalyticsProperties(
        @Valid @DefaultValue KafkaSpec kafka,
        @Valid @DefaultValue ClickHouseSpec clickhouse
) {

    @Builder
    public record KafkaSpec(
            @NotBlank @DefaultValue("boot.agent.conversation.traces") String topic,
            @DefaultValue("true") boolean enabled
    ) {
    }

    @Builder
    public record ClickHouseSpec(
            @NotBlank @DefaultValue("jdbc:ch://localhost:8123/boot_analytics") String jdbcUrl,
            @NotBlank @DefaultValue("analytics") String username,
            @DefaultValue("") String password,
            @NotBlank @DefaultValue("boot_analytics") String database,
            @DefaultValue("true") boolean autoInitSchema,
            @Min(1) @DefaultValue("10") int maxPoolSize,
            @Min(0) @DefaultValue("2") int minIdle,
            @Min(100) @DefaultValue("5000") long connectionTimeoutMs,
            @DefaultValue("-1") long initializationFailTimeoutMs
    ) {
        public static ClickHouseSpec forTest(String database, boolean autoInitSchema) {
            return new ClickHouseSpec("jdbc:ch://localhost:8123/" + database,
                    "analytics", "", database, autoInitSchema, 10, 2, 5000L, -1L);
        }

        @AssertTrue(message = "min-idle must be <= max-pool-size")
        boolean isPoolSizeConsistent() {
            return minIdle <= maxPoolSize;
        }
    }
}
