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
) implements PageableQuery {

    public static SpanLogsQueryRequest empty() {
        return SpanLogsQueryRequest.builder().build();
    }
}
