package com.boot.agent.logging.internal;

import com.boot.agent.logging.api.TraceCompletedEvent;
import com.boot.agent.logging.api.TraceSink;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Asynchronously dispatches {@link TraceCompletedEvent} to all registered
 * {@link TraceSink}s (local multi-JSON file storage and future Kafka analytics publishers).
 */
@Slf4j
@Component
class TraceEventDispatcher {

    private final List<TraceSink> sinks;

    TraceEventDispatcher(List<TraceSink> sinks) {
        this.sinks = new ArrayList<>(sinks);
        AnnotationAwareOrderComparator.sort(this.sinks);
    }

    @Async
    @EventListener
    void onTraceCompleted(TraceCompletedEvent event) {
        if (event == null || event.trace() == null) return;
        log.debug("[TRACE-LOG] [DISPATCH] conversation={}, topic={}, publishedAt={}",
                event.conversationId(), event.kafkaTopic(), event.publishedAt());
        for (TraceSink sink : this.sinks) {
            try {
                sink.write(event.trace());
            } catch (Exception ex) {
                log.error("[TRACE-LOG] [SINK-ERROR] sink={}, traceId={}, error={}", sink.getClass().getSimpleName(), event.trace().traceId(), ex.getMessage());
            }
        }
    }
}
