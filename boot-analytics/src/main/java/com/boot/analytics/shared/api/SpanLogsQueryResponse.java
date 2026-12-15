package com.boot.analytics.shared.api;

import lombok.Builder;

import java.time.Instant;
import java.util.List;

/**
 * Paginated response returned by the {@code QUERY /api/v1/analytics/logs/spans} endpoint.
 */
@Builder
public record SpanLogsQueryResponse(
        long totalCount,
        int limit,
        int offset,
        List<SpanLogEntry> spans
) {
    public SpanLogsQueryResponse {
        spans = spans != null ? List.copyOf(spans) : List.of();
    }

    /**
     * Flat database row projection from ClickHouse {@code agent_trace_spans}.
     */
    @Builder
    public record SpanLogEntry(
            String traceId,
            String spanId,
            String parentSpanId,
            String conversationId,
            String spanType,
            String name,
            String status,
            Instant startTime,
            Instant endTime,
            long durationMs,
            String attributesJson
    ) {
    }
}
