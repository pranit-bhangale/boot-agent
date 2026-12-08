package com.boot.analytics.storage.api;

import com.boot.analytics.shared.api.AnalyticsSummary;
import com.boot.analytics.shared.api.ConversationTraceMessage;
import com.boot.analytics.shared.api.ConversationTraceView;
import com.boot.analytics.shared.api.LogsQueryRequest;
import com.boot.analytics.shared.api.LogsQueryResponse;
import com.boot.analytics.shared.api.SpanLogsQueryRequest;
import com.boot.analytics.shared.api.SpanLogsQueryResponse;

import java.util.List;
import java.util.Optional;

/**
 * Storage port abstracting ClickHouse persistence and analytical queries.
 */
public interface TraceStoragePort {

    void saveTrace(ConversationTraceMessage trace);

    AnalyticsSummary getSummary();

    List<ConversationTraceView> findTurnsByConversation(String conversationId, int limit);

    Optional<ConversationTraceView> findTraceById(String traceId);

    LogsQueryResponse queryLogs(LogsQueryRequest filter);

    SpanLogsQueryResponse querySpanLogs(SpanLogsQueryRequest filter);
}
