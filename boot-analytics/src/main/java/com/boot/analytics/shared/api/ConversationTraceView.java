package com.boot.analytics.shared.api;

import lombok.Builder;

import java.time.Instant;
import java.util.List;

/**
 * Read projection combining a turn record with its ordered parent-child spans.
 */
@Builder(toBuilder = true)
public record ConversationTraceView(
        String traceId,
        String conversationId,
        int turnSequence,
        String channel,
        Instant timestamp,
        long durationMs,
        String finalStatus,
        String model,
        int promptTokens,
        int completionTokens,
        int totalTokens,
        boolean blockedByGuardrail,
        boolean abortedByHuman,
        String userPrompt,
        String finalResponse,
        List<SpanView> spans
) {
    public ConversationTraceView {
        spans = spans != null ? List.copyOf(spans) : List.of();
    }

    @Builder(toBuilder = true)
    public record SpanView(
            String spanId,
            String parentSpanId,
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
