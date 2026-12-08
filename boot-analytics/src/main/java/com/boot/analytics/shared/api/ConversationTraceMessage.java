package com.boot.analytics.shared.api;

import jakarta.validation.constraints.NotBlank;
import lombok.Builder;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Canonical conversation trace payload consumed from Kafka ({@code boot.agent.conversation.traces})
 * matching {@code boot-ai}'s {@code ConversationTrace} schema.
 */
@Builder
public record ConversationTraceMessage(
        String schemaVersion,
        @NotBlank String eventId,
        @NotBlank String traceId,
        @NotBlank String conversationId,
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
        List<TraceSpanItem> spans
) {
    public ConversationTraceMessage {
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

    @Builder
    public record TraceSpanItem(
            String spanId,
            String parentSpanId,
            String spanType,
            String name,
            String status,
            Instant startTime,
            Instant endTime,
            long durationMs,
            Map<String, Object> attributes
    ) {
        public TraceSpanItem {
            attributes = attributes != null ? Map.copyOf(attributes) : Map.of();
        }
    }
}
