package com.boot.analytics.shared.api;

import com.boot.analytics.shared.api.ConversationTraceView.SpanView;
import lombok.Builder;

import java.time.Instant;
import java.util.List;

/**
 * Full database log projection for a conversation turn stored in ClickHouse {@code agent_conversation_turns}.
 */
@Builder(toBuilder = true)
public record ConversationLogEntry(
        String eventId,
        String traceId,
        String conversationId,
        int turnSequence,
        Instant timestamp,
        Instant endTime,
        long durationMs,
        String channel,
        String finalStatus,
        String model,
        int llmCalls,
        int promptTokens,
        int completionTokens,
        int totalTokens,
        long cacheReadTokens,
        boolean blockedByGuardrail,
        String blockedPhase,
        String blockedRule,
        int guardrailChecks,
        boolean abortedByHuman,
        String hitlMode,
        int hitlApproved,
        int hitlDenied,
        int hitlAborted,
        List<String> toolsCalled,
        String userPrompt,
        String finalResponse,
        List<SpanView> spans
) {
    public ConversationLogEntry {
        toolsCalled = toolsCalled != null ? List.copyOf(toolsCalled) : List.of();
        spans = spans != null ? List.copyOf(spans) : List.of();
    }
}
