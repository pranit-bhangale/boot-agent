package com.boot.agent.logging.api;

import lombok.Builder;

import java.time.Instant;
import java.util.Map;

/**
 * Immutable parent-child span node within a {@link Trace}, designed for 1:1 ClickHouse mapping.
 */
@Builder(toBuilder = true)
public record TraceSpan(
        String spanId,
        String parentSpanId,
        SpanType spanType,
        String name,
        String status,
        Instant startTime,
        Instant endTime,
        long durationMs,
        Map<String, Object> attributes
) {
    public TraceSpan {
        attributes = attributes != null ? Map.copyOf(attributes) : Map.of();
    }
}
