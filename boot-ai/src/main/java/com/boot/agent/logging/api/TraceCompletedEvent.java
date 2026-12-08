package com.boot.agent.logging.api;

import lombok.Builder;

import java.time.Instant;

/**
 * Spring Modulith domain event published when the final response for a chat turn completes.
 * Ready to be consumed by local file sinks and a downstream Kafka analytics producer.
 */
@Builder
public record TraceCompletedEvent(
        String kafkaTopic,
        String conversationId,
        Trace trace,
        Instant publishedAt
) {
    public static TraceCompletedEvent of(String kafkaTopic, Trace trace) {
        return TraceCompletedEvent.builder()
                .kafkaTopic(kafkaTopic)
                .conversationId(trace.conversationId())
                .trace(trace)
                .publishedAt(Instant.now())
                .build();
    }
}
