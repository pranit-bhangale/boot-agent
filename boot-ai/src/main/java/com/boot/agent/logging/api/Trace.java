package com.boot.agent.logging.api;

import lombok.Builder;

import java.time.Instant;
import java.util.List;

/**
 * Complete, schema-versioned conversation turn trace ready for per-conversation JSON persistence
 * and downstream Kafka + ClickHouse analytics ingestion.
 */
@Builder(toBuilder = true)
public record Trace(
        String schemaVersion,
        String eventId,
        String traceId,
        String conversationId,
        int turnSequence,
        String channel,
        Instant timestamp,
        Instant endTime,
        long durationMs,
        String userPrompt,
        String finalResponse,
        String finalStatus,
        boolean blockedByGuardrail,
        boolean abortedByHuman,
        TokenUsageSummary tokenSummary,
        GuardrailTraceSummary guardrailSummary,
        HitlTraceSummary hitlSummary,
        List<String> toolsCalled,
        List<TraceSpan> spans
) {
    public Trace {
        if (schemaVersion == null || schemaVersion.isBlank()) schemaVersion = "1.0";
        toolsCalled = toolsCalled != null ? List.copyOf(toolsCalled) : List.of();
        spans = spans != null ? List.copyOf(spans) : List.of();
    }

    @Builder
    public record TokenUsageSummary(
            String model,
            int llmCalls,
            int promptTokens,
            int completionTokens,
            int totalTokens,
            long cacheReadTokens
    ) {
    }

    @Builder
    public record GuardrailTraceSummary(
            boolean blocked,
            String blockedPhase,
            String blockedRule,
            int checksCount
    ) {
    }

    @Builder
    public record HitlTraceSummary(
            String mode,
            int approvedCount,
            int deniedCount,
            int abortedCount
    ) {
    }
}
