package com.boot.analytics.shared.api;

import lombok.Builder;

import java.time.Instant;

/**
 * Modulith domain event published when a conversation trace is ingested into ClickHouse.
 */
@Builder
public record TraceIngestedEvent(
        String traceId,
        String conversationId,
        int spanCount,
        int totalTokens,
        boolean success,
        String errorDetail,
        Instant timestamp
) {
    public static TraceIngestedEvent ok(String traceId, String conversationId, int spanCount, int totalTokens) {
        return TraceIngestedEvent.builder()
                .traceId(traceId)
                .conversationId(conversationId)
                .spanCount(spanCount)
                .totalTokens(totalTokens)
                .success(true)
                .timestamp(Instant.now())
                .build();
    }

    public static TraceIngestedEvent failed(String traceId, String conversationId, String errorDetail) {
        return TraceIngestedEvent.builder()
                .traceId(traceId)
                .conversationId(conversationId)
                .success(false)
                .errorDetail(errorDetail)
                .timestamp(Instant.now())
                .build();
    }
}
