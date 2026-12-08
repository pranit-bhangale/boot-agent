package com.boot.analytics.shared.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Builder;

import java.time.Instant;

/**
 * Filter and pagination criteria submitted via HTTP {@code QUERY} to search stored conversation logs.
 */
@Builder
public record LogsQueryRequest(
        @Size(max = 64) String conversationId,
        @Size(max = 64) String traceId,
        @Size(max = 32) String channel,
        @Size(max = 32) String finalStatus,
        @Size(max = 128) String model,
        Boolean blockedByGuardrail,
        Boolean abortedByHuman,
        @Size(max = 128) String toolName,
        @Size(max = 200) String searchText,
        Instant from,
        Instant to,
        Boolean includeSpans,
        String sortDirection,
        @Min(1) @Max(200) Integer limit,
        @Min(0) Integer offset
) {
    private static final int DEFAULT_LIMIT = 50;
    private static final int MAX_LIMIT = 200;

    public static LogsQueryRequest empty() {
        return LogsQueryRequest.builder().build();
    }

    public int resolvedLimit() {
        return this.limit != null ? Math.clamp(this.limit, 1, MAX_LIMIT) : DEFAULT_LIMIT;
    }

    public int resolvedOffset() {
        return this.offset != null ? Math.max(0, this.offset) : 0;
    }

    public boolean resolvedIncludeSpans() {
        return Boolean.TRUE.equals(this.includeSpans);
    }

    public boolean ascending() {
        return "ASC".equalsIgnoreCase(this.sortDirection);
    }
}
