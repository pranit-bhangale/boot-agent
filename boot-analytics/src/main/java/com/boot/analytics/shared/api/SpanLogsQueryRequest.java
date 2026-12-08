package com.boot.analytics.shared.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Builder;

import java.time.Instant;

/**
 * Filter and pagination criteria submitted via HTTP {@code QUERY} to search stored span logs.
 */
@Builder
public record SpanLogsQueryRequest(
        @Size(max = 64) String conversationId,
        @Size(max = 64) String traceId,
        @Size(max = 64) String spanType,
        @Size(max = 32) String status,
        @Size(max = 128) String name,
        Instant from,
        Instant to,
        String sortDirection,
        @Min(1) @Max(200) Integer limit,
        @Min(0) Integer offset
) {
    private static final int DEFAULT_LIMIT = 50;
    private static final int MAX_LIMIT = 200;

    public static SpanLogsQueryRequest empty() {
        return SpanLogsQueryRequest.builder().build();
    }

    public int resolvedLimit() {
        return this.limit != null ? Math.clamp(this.limit, 1, MAX_LIMIT) : DEFAULT_LIMIT;
    }

    public int resolvedOffset() {
        return this.offset != null ? Math.max(0, this.offset) : 0;
    }

    public boolean ascending() {
        return "ASC".equalsIgnoreCase(this.sortDirection);
    }
}
