package com.boot.analytics.shared.api;

import lombok.Builder;

/**
 * Aggregated analytics KPIs queried from ClickHouse.
 */
@Builder
public record AnalyticsSummary(
        long totalTurns,
        long totalTokens,
        long blockedTurns,
        long abortedTurns,
        double avgDurationMs
) {
}
