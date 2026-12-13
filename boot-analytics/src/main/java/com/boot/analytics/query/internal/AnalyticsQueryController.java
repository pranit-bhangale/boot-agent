package com.boot.analytics.query.internal;

import com.boot.analytics.query.api.HttpQuery;
import com.boot.analytics.shared.api.AnalyticsSummary;
import com.boot.analytics.shared.api.ConversationTraceView;
import com.boot.analytics.shared.api.LogsQueryRequest;
import com.boot.analytics.shared.api.LogsQueryResponse;
import com.boot.analytics.shared.api.SpanLogsQueryRequest;
import com.boot.analytics.shared.api.SpanLogsQueryResponse;
import com.boot.analytics.storage.api.TraceStoragePort;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;

/**
 * OAuth2- &amp; HTTP-Basic-secured REST, SSE, and HTTP {@code QUERY} API exposing ClickHouse
 * conversation logs, turn analytics, span trees, and real-time ingestion updates.
 */
@RestController
@RequestMapping("/api/v1/analytics")
@PreAuthorize("@analyticsAccessPolicy.canRead(authentication)")
@RequiredArgsConstructor
class AnalyticsQueryController {

    private static final Pattern SAFE_ID = Pattern.compile("^[a-zA-Z0-9._-]{1,64}$");

    private final TraceStoragePort storage;
    private final AnalyticsLiveStreamBroker liveStreamBroker;

    private static void validateRequiredId(String value, String fieldName) {
        if (value == null || !SAFE_ID.matcher(value).matches()) {
            throw new IllegalArgumentException("""
                    Invalid %s format.\
                    """.formatted(fieldName));
        }
    }

    private static void validateIdIfPresent(String value, String fieldName) {
        if (value != null && !value.isBlank() && !SAFE_ID.matcher(value.trim()).matches()) {
            throw new IllegalArgumentException("""
                    Invalid %s format.\
                    """.formatted(fieldName));
        }
    }

    private static void validateTimeRange(Instant from, Instant to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("'from' must not be after 'to'.");
        }
    }

    private static void validateQueryFilters(String conversationId, String traceId, Instant from, Instant to) {
        validateIdIfPresent(conversationId, "conversationId");
        validateIdIfPresent(traceId, "traceId");
        validateTimeRange(from, to);
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter stream() {
        return this.liveStreamBroker.subscribe();
    }

    @GetMapping("/summary")
    ResponseEntity<AnalyticsSummary> summary() {
        return ResponseEntity.ok(this.storage.getSummary());
    }

    @GetMapping("/conversations/{conversationId}/turns")
    ResponseEntity<List<ConversationTraceView>> conversationTurns(
            @PathVariable String conversationId,
            @RequestParam(defaultValue = "50") int limit
    ) {
        validateRequiredId(conversationId, "conversationId");
        return ResponseEntity.ok(this.storage.findTurnsByConversation(conversationId, limit));
    }

    @GetMapping("/traces/{traceId}")
    ResponseEntity<ConversationTraceView> traceById(@PathVariable String traceId) {
        validateRequiredId(traceId, "traceId");
        return this.storage.findTraceById(traceId)
                .map(ResponseEntity::ok)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trace not found."));
    }

    /**
     * Queries stored ClickHouse conversation turn logs using custom HTTP {@code QUERY} method.
     */
    @HttpQuery("/logs")
    ResponseEntity<LogsQueryResponse> queryLogs(@RequestBody(required = false) @Valid LogsQueryRequest request) {
        LogsQueryRequest effective = request != null ? request : LogsQueryRequest.empty();
        validateQueryFilters(effective.conversationId(), effective.traceId(), effective.from(), effective.to());
        return ResponseEntity.ok(this.storage.queryLogs(effective));
    }

    /**
     * Queries stored ClickHouse trace span logs directly using custom HTTP {@code QUERY} method.
     */
    @HttpQuery("/logs/spans")
    ResponseEntity<SpanLogsQueryResponse> querySpanLogs(@RequestBody(required = false) @Valid SpanLogsQueryRequest request) {
        SpanLogsQueryRequest effective = request != null ? request : SpanLogsQueryRequest.empty();
        validateQueryFilters(effective.conversationId(), effective.traceId(), effective.from(), effective.to());
        return ResponseEntity.ok(this.storage.querySpanLogs(effective));
    }
}
