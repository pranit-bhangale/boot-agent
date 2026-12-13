package com.boot.analytics.query.internal;

import com.boot.analytics.shared.api.AnalyticsSummary;
import com.boot.analytics.shared.api.TraceIngestedEvent;
import com.boot.analytics.storage.api.TraceStoragePort;
import jakarta.annotation.PreDestroy;
import lombok.Builder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Real-time SSE broker pushing instant {@link TraceIngestedEvent} updates and periodic
 * ClickHouse database delta checks to connected admin dashboard clients.
 */
@Slf4j
@Component
class AnalyticsLiveStreamBroker {

    private static final long EMITTER_TIMEOUT_MS = 0L;
    private static final long POLL_INTERVAL_SECONDS = 3L;
    private static final long HEARTBEAT_SECONDS = 15L;

    private final TraceStoragePort storage;
    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();
    private final AtomicReference<AnalyticsSummary> lastKnownSummary = new AtomicReference<>();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(
            r -> {
                Thread thread = new Thread(r, "analytics-sse-watcher");
                thread.setDaemon(true);
                return thread;
            });

    AnalyticsLiveStreamBroker(TraceStoragePort storage) {
        this.storage = storage;
        this.scheduler.scheduleWithFixedDelay(this::checkDatabaseChanges, POLL_INTERVAL_SECONDS, POLL_INTERVAL_SECONDS, TimeUnit.SECONDS);
        this.scheduler.scheduleWithFixedDelay(this::sendHeartbeat, HEARTBEAT_SECONDS, HEARTBEAT_SECONDS, TimeUnit.SECONDS);
    }

    SseEmitter subscribe() {
        SseEmitter emitter = new SseEmitter(EMITTER_TIMEOUT_MS);
        this.emitters.add(emitter);
        emitter.onCompletion(() -> this.emitters.remove(emitter));
        emitter.onTimeout(() -> this.emitters.remove(emitter));
        emitter.onError(ignored -> this.emitters.remove(emitter));
        AnalyticsSummary summary = safeSummary();
        if (summary != null) this.lastKnownSummary.compareAndSet(null, summary);
        sendToEmitter(emitter, "connected", StreamNotification.builder()
                .eventType("connected")
                .success(true)
                .summary(summary)
                .timestamp(Instant.now())
                .build());
        return emitter;
    }

    private AnalyticsSummary safeSummary() {
        try {
            return this.storage.getSummary();
        } catch (Exception ex) {
            log.debug("[STREAM] Unable to poll ClickHouse summary: {}", ex.getMessage());
            return null;
        }
    }

    private void sendToEmitter(SseEmitter emitter, String eventName, StreamNotification payload) {
        try {
            emitter.send(SseEmitter.event()
                    .name(eventName)
                    .data(payload));
        } catch (IOException | IllegalStateException ex) {
            this.emitters.remove(emitter);
            emitter.complete();
        }
    }

    @EventListener
    void onTraceIngested(TraceIngestedEvent event) {
        if (this.emitters.isEmpty() || event == null) return;
        AnalyticsSummary summary = safeSummary();
        if (summary != null) this.lastKnownSummary.set(summary);
        broadcast("trace-ingested", StreamNotification.builder()
                .eventType("trace-ingested")
                .traceId(event.traceId())
                .conversationId(event.conversationId())
                .spanCount(event.spanCount())
                .totalTokens(event.totalTokens())
                .success(event.success())
                .summary(summary)
                .timestamp(event.timestamp() != null ? event.timestamp() : Instant.now())
                .build());
    }

    private void broadcast(String eventName, StreamNotification payload) {
        for (SseEmitter emitter : this.emitters) {
            sendToEmitter(emitter, eventName, payload);
        }
    }

    int subscriberCount() {
        return this.emitters.size();
    }

    private void checkDatabaseChanges() {
        if (this.emitters.isEmpty()) return;
        AnalyticsSummary current = safeSummary();
        if (current == null) return;
        AnalyticsSummary previous = this.lastKnownSummary.getAndSet(current);
        if (previous != null && !previous.equals(current)) {
            broadcast("db-updated", StreamNotification.builder()
                    .eventType("db-updated")
                    .success(true)
                    .summary(current)
                    .timestamp(Instant.now())
                    .build());
        }
    }

    private void sendHeartbeat() {
        if (this.emitters.isEmpty()) return;
        broadcast("heartbeat", StreamNotification.builder()
                .eventType("heartbeat")
                .success(true)
                .timestamp(Instant.now())
                .build());
    }

    @PreDestroy
    void shutdown() {
        for (SseEmitter emitter : this.emitters) {
            emitter.complete();
        }
        this.emitters.clear();
        this.scheduler.shutdownNow();
    }

    @Builder
    record StreamNotification(
            String eventType,
            String traceId,
            String conversationId,
            int spanCount,
            int totalTokens,
            boolean success,
            AnalyticsSummary summary,
            Instant timestamp
    ) {
    }
}
