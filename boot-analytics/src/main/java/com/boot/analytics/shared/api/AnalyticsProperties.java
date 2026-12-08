package com.boot.analytics.shared.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Validated configuration properties for Kafka ingestion and ClickHouse persistence.
 */
@Validated
@ConfigurationProperties(prefix = "boot.analytics")
public record AnalyticsProperties(
        @Valid KafkaSpec kafka,
        @Valid ClickHouseSpec clickhouse
) {
    public AnalyticsProperties {
        if (kafka == null) kafka = new KafkaSpec("boot.agent.conversation.traces", true);
        if (clickhouse == null) clickhouse = new ClickHouseSpec("boot_analytics", true);
    }

    public record KafkaSpec(
            @NotBlank @DefaultValue("boot.agent.conversation.traces") String topic,
            @DefaultValue("true") boolean enabled
    ) {
    }

    public record ClickHouseSpec(
            @NotBlank @DefaultValue("boot_analytics") String database,
            @DefaultValue("true") boolean autoInitSchema
    ) {
    }
}
