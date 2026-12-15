package com.boot.analytics.audit.internal;

import com.boot.analytics.shared.api.TraceIngestedEvent;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Asynchronous virtual-thread listener recording Micrometer metrics and structured audit logs
 * for trace ingestion into ClickHouse.
 */
@Slf4j
@Component
class AnalyticsAuditListener {

    private final MeterRegistry meters;

    AnalyticsAuditListener(MeterRegistry meters) {
        this.meters = meters;
    }

    @Async
    @EventListener
    void onTraceIngested(TraceIngestedEvent event) {
        this.meters.counter(
                "boot.analytics.traces.ingested",
                "success", String.valueOf(event.success())).increment();
        if (event.success()) {
            this.meters.counter("boot.analytics.tokens.ingested").increment(event.totalTokens());
            log.info("[ANALYTICS-AUDIT] [INGESTED] traceId={}, conversation={}, spans={}, totalTokens={}, at={}",
                    event.traceId(), event.conversationId(), event.spanCount(), event.totalTokens(), event.timestamp());
        } else {
            log.warn("[ANALYTICS-AUDIT] [FAILED] traceId={}, conversation={}, error={}, at={}",
                    event.traceId(), event.conversationId(), event.errorDetail(), event.timestamp());
        }
    }
}
