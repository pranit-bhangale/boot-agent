package com.boot.agent.chat.api;

import lombok.Builder;

import java.time.Instant;

/**
 * Modulith domain event published when an agent conversation turn completes or is blocked.
 */
@Builder
public record ChatTurnCompletedEvent(
        String conversationId,
        boolean blockedByGuardrail,
        boolean abortedByHuman,
        long durationMs,
        Instant timestamp
) {
    public ChatTurnCompletedEvent {
        if (timestamp == null) {
            timestamp = Instant.now();
        }
    }

    public static ChatTurnCompletedEvent of(
            String conversationId,
            boolean blockedByGuardrail,
            boolean abortedByHuman,
            long durationMs
    ) {
        return ChatTurnCompletedEvent.builder()
                .conversationId(conversationId)
                .blockedByGuardrail(blockedByGuardrail)
                .abortedByHuman(abortedByHuman)
                .durationMs(durationMs)
                .timestamp(Instant.now())
                .build();
    }
}
