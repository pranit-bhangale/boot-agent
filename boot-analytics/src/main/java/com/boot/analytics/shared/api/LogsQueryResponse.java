package com.boot.analytics.shared.api;

import lombok.Builder;

import java.util.List;

/**
 * Paginated response returned by the {@code QUERY /api/v1/analytics/logs} endpoint.
 */
@Builder
public record LogsQueryResponse(
        long totalCount,
        int limit,
        int offset,
        List<ConversationLogEntry> logs
) {
    public LogsQueryResponse {
        logs = logs != null ? List.copyOf(logs) : List.of();
    }
}
