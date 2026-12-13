package com.boot.analytics.shared.api;

import jakarta.validation.Valid;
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
        @Valid KafkaSpec kafka,
        @Valid ClickHouseSpec clickhouse
) {
    public AnalyticsProperties {
        if (kafka == null) kafka = KafkaSpec.builder().topic("boot.agent.conversation.traces").enabled(true).build();
        if (clickhouse == null) {
            clickhouse = ClickHouseSpec.builder()
                    .jdbcUrl("jdbc:ch://localhost:8123/boot_analytics")
                    .username("analytics")
                    .password("pass")
                    .database("boot_analytics")
                    .autoInitSchema(true)
                    .maxPoolSize(10)
                    .minIdle(2)
                    .connectionTimeoutMs(5000L)
                    .initializationFailTimeoutMs(-1L)
                    .build();
        }
    }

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
        public ClickHouseSpec(String database, boolean autoInitSchema) {
            this(
                    "jdbc:ch://localhost:8123/" + database,
                    "analytics",
                    "",
                    database,
                    autoInitSchema,
                    10,
                    2,
                    5000L,
                    -1L
            );
        }
    }
}
