package com.boot.analytics.storage.internal;

import com.boot.analytics.shared.api.AnalyticsProperties;
import com.boot.analytics.shared.api.AnalyticsSummary;
import com.boot.analytics.shared.api.ConversationLogEntry;
import com.boot.analytics.shared.api.ConversationTraceMessage;
import com.boot.analytics.shared.api.ConversationTraceMessage.GuardrailTraceSummary;
import com.boot.analytics.shared.api.ConversationTraceMessage.HitlTraceSummary;
import com.boot.analytics.shared.api.ConversationTraceMessage.TokenUsageSummary;
import com.boot.analytics.shared.api.ConversationTraceMessage.TraceSpanItem;
import com.boot.analytics.shared.api.ConversationTraceView;
import com.boot.analytics.shared.api.ConversationTraceView.SpanView;
import com.boot.analytics.shared.api.LogsQueryRequest;
import com.boot.analytics.shared.api.LogsQueryResponse;
import com.boot.analytics.shared.api.SpanLogsQueryRequest;
import com.boot.analytics.shared.api.SpanLogsQueryResponse;
import com.boot.analytics.shared.api.SpanLogsQueryResponse.SpanLogEntry;
import com.boot.analytics.storage.api.TraceStoragePort;
import org.jspecify.annotations.NonNull;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

import java.sql.Array;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * ClickHouse-backed implementation of {@link TraceStoragePort} using parameterized JDBC batch writes
 * and read projections.
 */
@Repository
class ClickHouseTraceRepository implements TraceStoragePort {

    private static final JsonMapper MAPPER = JsonMapper.shared();

    private final JdbcTemplate jdbcTemplate;
    private final ClickHouseSchemaInitializer schemaInitializer;
    private final String db;

    ClickHouseTraceRepository(
            JdbcTemplate jdbcTemplate,
            ClickHouseSchemaInitializer schemaInitializer,
            AnalyticsProperties properties
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.schemaInitializer = schemaInitializer;
        this.db = ClickHouseSchemaInitializer.validateDbIdentifier(properties.clickhouse().database());
    }

    @Override
    public void saveTrace(ConversationTraceMessage trace) {
        this.schemaInitializer.ensureSchema();
        TokenUsageSummary tokens = trace.tokenSummary() != null
                ? trace.tokenSummary() : TokenUsageSummary.builder().model("unknown").build();
        GuardrailTraceSummary guardrails = trace.guardrailSummary() != null
                ? trace.guardrailSummary() : GuardrailTraceSummary.builder().build();
        HitlTraceSummary hitl = trace.hitlSummary() != null
                ? trace.hitlSummary() : HitlTraceSummary.builder().mode("UNKNOWN").build();
        Instant start = trace.timestamp() != null ? trace.timestamp() : Instant.now();
        Instant end = trace.endTime() != null ? trace.endTime() : start;
        String insertTurnSql = """
                INSERT INTO %s.agent_conversation_turns (
                    event_id, trace_id, conversation_id, turn_sequence, timestamp, end_time, duration_ms,
                    channel, final_status, model, llm_calls, prompt_tokens, completion_tokens, total_tokens,
                    cache_read_tokens, blocked_by_guardrail, blocked_phase, blocked_rule, guardrail_checks,
                    aborted_by_human, hitl_mode, hitl_approved, hitl_denied, hitl_aborted, tools_called,
                    user_prompt, final_response
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.formatted(this.db);
        String[] toolsArray = trace.toolsCalled().toArray(String[]::new);
        this.jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(insertTurnSql);
            ps.setString(1, trace.eventId());
            ps.setString(2, trace.traceId());
            ps.setString(3, trace.conversationId());
            ps.setInt(4, Math.max(0, trace.turnSequence()));
            ps.setTimestamp(5, Timestamp.from(start));
            ps.setTimestamp(6, Timestamp.from(end));
            ps.setLong(7, Math.max(0L, trace.durationMs()));
            ps.setString(8, safeText(trace.channel(), "REST"));
            ps.setString(9, safeText(trace.finalStatus(), "COMPLETED"));
            ps.setString(10, safeText(tokens.model(), "unknown"));
            ps.setInt(11, Math.max(0, tokens.llmCalls()));
            ps.setInt(12, Math.max(0, tokens.promptTokens()));
            ps.setInt(13, Math.max(0, tokens.completionTokens()));
            ps.setInt(14, Math.max(0, tokens.totalTokens()));
            ps.setLong(15, Math.max(0L, tokens.cacheReadTokens()));
            ps.setInt(16, trace.blockedByGuardrail() ? 1 : 0);
            ps.setString(17, guardrails.blockedPhase());
            ps.setString(18, guardrails.blockedRule());
            ps.setInt(19, Math.max(0, guardrails.checksCount()));
            ps.setInt(20, trace.abortedByHuman() ? 1 : 0);
            ps.setString(21, safeText(hitl.mode(), "UNKNOWN"));
            ps.setInt(22, Math.max(0, hitl.approvedCount()));
            ps.setInt(23, Math.max(0, hitl.deniedCount()));
            ps.setInt(24, Math.max(0, hitl.abortedCount()));
            Array sqlArray = con.createArrayOf("String", toolsArray);
            ps.setArray(25, sqlArray);
            ps.setString(26, safeText(trace.userPrompt(), ""));
            ps.setString(27, safeText(trace.finalResponse(), ""));
            return ps;
        });
        List<TraceSpanItem> spans = trace.spans();
        if (!spans.isEmpty()) {
            String insertSpanSql = """
                    INSERT INTO %s.agent_trace_spans (
                        trace_id, span_id, parent_span_id, conversation_id, span_type, name, status,
                        start_time, end_time, duration_ms, attributes_json
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """.formatted(this.db);
            this.jdbcTemplate.batchUpdate(insertSpanSql, new BatchPreparedStatementSetter() {

                @Override
                public void setValues(@NonNull PreparedStatement ps, int i) throws SQLException {
                    TraceSpanItem span = spans.get(i);
                    Instant sStart = span.startTime() != null ? span.startTime() : start;
                    Instant sEnd = span.endTime() != null ? span.endTime() : sStart;
                    ps.setString(1, trace.traceId());
                    ps.setString(2, safeText(span.spanId(), ""));
                    ps.setString(3, span.parentSpanId());
                    ps.setString(4, trace.conversationId());
                    ps.setString(5, safeText(span.spanType(), "UNKNOWN"));
                    ps.setString(6, safeText(span.name(), ""));
                    ps.setString(7, safeText(span.status(), "COMPLETED"));
                    ps.setTimestamp(8, Timestamp.from(sStart));
                    ps.setTimestamp(9, Timestamp.from(sEnd));
                    ps.setLong(10, Math.max(0L, span.durationMs()));
                    ps.setString(11, toJson(span.attributes()));
                }

                @Override
                public int getBatchSize() {
                    return spans.size();
                }
            });
        }
    }

    @Override
    public AnalyticsSummary getSummary() {
        String sql = """
                SELECT
                    count() AS total_turns,
                    coalesce(sum(total_tokens), 0) AS total_tokens,
                    coalesce(sum(blocked_by_guardrail), 0) AS blocked_turns,
                    coalesce(sum(aborted_by_human), 0) AS aborted_turns,
                    coalesce(avg(duration_ms), 0) AS avg_duration_ms
                FROM %s.agent_conversation_turns FINAL
                """.formatted(this.db);
        return this.jdbcTemplate.queryForObject(sql, (rs, _) -> AnalyticsSummary.builder()
                .totalTurns(rs.getLong("total_turns"))
                .totalTokens(rs.getLong("total_tokens"))
                .blockedTurns(rs.getLong("blocked_turns"))
                .abortedTurns(rs.getLong("aborted_turns"))
                .avgDurationMs(rs.getDouble("avg_duration_ms"))
                .build());
    }

    @Override
    public List<ConversationTraceView> findTurnsByConversation(String conversationId, int limit) {
        int safeLimit = Math.clamp(limit, 1, 200);
        String sql = """
                SELECT trace_id, conversation_id, turn_sequence, channel, timestamp, duration_ms,
                       final_status, model, prompt_tokens, completion_tokens, total_tokens,
                       blocked_by_guardrail, aborted_by_human, user_prompt, final_response
                FROM %s.agent_conversation_turns FINAL
                WHERE conversation_id = ?
                ORDER BY turn_sequence ASC, timestamp ASC
                LIMIT ?
                """.formatted(this.db);
        return this.jdbcTemplate.query(sql, (rs, _) -> mapTraceView(rs, List.of()), conversationId, safeLimit);
    }

    @Override
    public Optional<ConversationTraceView> findTraceById(String traceId) {
        String turnSql = """
                SELECT trace_id, conversation_id, turn_sequence, channel, timestamp, duration_ms,
                       final_status, model, prompt_tokens, completion_tokens, total_tokens,
                       blocked_by_guardrail, aborted_by_human, user_prompt, final_response
                FROM %s.agent_conversation_turns FINAL
                WHERE trace_id = ?
                LIMIT 1
                """.formatted(this.db);
        List<ConversationTraceView> found = this.jdbcTemplate.query(turnSql, (rs, _) -> mapTraceView(rs, List.of()), traceId);
        if (found.isEmpty()) return Optional.empty();
        List<SpanView> spans = findSpansByTraceIds(List.of(traceId)).getOrDefault(traceId, List.of());
        ConversationTraceView head = found.getFirst();
        return Optional.of(ConversationTraceView.builder()
                .traceId(head.traceId())
                .conversationId(head.conversationId())
                .turnSequence(head.turnSequence())
                .channel(head.channel())
                .timestamp(head.timestamp())
                .durationMs(head.durationMs())
                .finalStatus(head.finalStatus())
                .model(head.model())
                .promptTokens(head.promptTokens())
                .completionTokens(head.completionTokens())
                .totalTokens(head.totalTokens())
                .blockedByGuardrail(head.blockedByGuardrail())
                .abortedByHuman(head.abortedByHuman())
                .userPrompt(head.userPrompt())
                .finalResponse(head.finalResponse())
                .spans(spans)
                .build());
    }

    @Override
    public LogsQueryResponse queryLogs(LogsQueryRequest filter) {
        SqlFilterBuilder where = new SqlFilterBuilder()
                .eqIfPresent("conversation_id", filter.conversationId())
                .eqIfPresent("trace_id", filter.traceId())
                .eqIfPresent("channel", filter.channel())
                .eqIfPresent("final_status", filter.finalStatus())
                .eqIfPresent("model", filter.model())
                .boolAsUInt8IfPresent("blocked_by_guardrail", filter.blockedByGuardrail())
                .boolAsUInt8IfPresent("aborted_by_human", filter.abortedByHuman())
                .arrayHasIfPresent(filter.toolName())
                .searchPromptOrResponseIfPresent(filter.searchText())
                .gteIfPresent("timestamp", filter.from())
                .lteIfPresent("timestamp", filter.to());
        int limit = filter.resolvedLimit();
        int offset = filter.resolvedOffset();
        String direction = filter.ascending() ? "ASC" : "DESC";
        String countSql = "SELECT count() FROM %s.agent_conversation_turns FINAL%s".formatted(this.db, where.whereClause());
        Long totalObj = this.jdbcTemplate.queryForObject(countSql, Long.class, where.paramsArray());
        long totalCount = totalObj != null ? totalObj : 0L;
        String dataSql = """
                SELECT event_id, trace_id, conversation_id, turn_sequence, timestamp, end_time, duration_ms,
                       channel, final_status, model, llm_calls, prompt_tokens, completion_tokens, total_tokens,
                       cache_read_tokens, blocked_by_guardrail, blocked_phase, blocked_rule, guardrail_checks,
                       aborted_by_human, hitl_mode, hitl_approved, hitl_denied, hitl_aborted, tools_called,
                       user_prompt, final_response
                FROM %s.agent_conversation_turns FINAL%s
                ORDER BY timestamp %s, turn_sequence %s
                LIMIT ? OFFSET ?
                """.formatted(this.db, where.whereClause(), direction, direction);
        List<ConversationLogEntry> rows = this.jdbcTemplate.query(
                dataSql,
                (rs, _) -> mapLogEntry(rs),
                where.paramsWithPagination(limit, offset)
        );
        if (filter.resolvedIncludeSpans() && !rows.isEmpty()) {
            List<String> traceIds = rows.stream().map(ConversationLogEntry::traceId).distinct().toList();
            Map<String, List<SpanView>> spansByTrace = findSpansByTraceIds(traceIds);
            rows = rows.stream()
                    .map(entry -> enrichWithSpans(entry, spansByTrace.getOrDefault(entry.traceId(), List.of())))
                    .toList();
        }
        return LogsQueryResponse.builder()
                .totalCount(totalCount)
                .limit(limit)
                .offset(offset)
                .logs(rows)
                .build();
    }

    @Override
    public SpanLogsQueryResponse querySpanLogs(SpanLogsQueryRequest filter) {
        SqlFilterBuilder where = new SqlFilterBuilder()
                .eqIfPresent("conversation_id", filter.conversationId())
                .eqIfPresent("trace_id", filter.traceId())
                .eqIfPresent("span_type", filter.spanType())
                .eqIfPresent("status", filter.status())
                .eqIfPresent("name", filter.name())
                .gteIfPresent("start_time", filter.from())
                .lteIfPresent("start_time", filter.to());
        int limit = filter.resolvedLimit();
        int offset = filter.resolvedOffset();
        String direction = filter.ascending() ? "ASC" : "DESC";
        String countSql = "SELECT count() FROM %s.agent_trace_spans FINAL%s".formatted(this.db, where.whereClause());
        Long totalObj = this.jdbcTemplate.queryForObject(countSql, Long.class, where.paramsArray());
        long totalCount = totalObj != null ? totalObj : 0L;
        String dataSql = """
                SELECT trace_id, span_id, parent_span_id, conversation_id, span_type, name, status,
                       start_time, end_time, duration_ms, attributes_json
                FROM %s.agent_trace_spans FINAL%s
                ORDER BY start_time %s, span_id %s
                LIMIT ? OFFSET ?
                """.formatted(this.db, where.whereClause(), direction, direction);
        List<SpanLogEntry> spans = this.jdbcTemplate.query(
                dataSql,
                (rs, _) -> SpanLogEntry.builder()
                        .traceId(rs.getString("trace_id"))
                        .spanId(rs.getString("span_id"))
                        .parentSpanId(rs.getString("parent_span_id"))
                        .conversationId(rs.getString("conversation_id"))
                        .spanType(rs.getString("span_type"))
                        .name(rs.getString("name"))
                        .status(rs.getString("status"))
                        .startTime(toInstant(rs.getTimestamp("start_time")))
                        .endTime(toInstant(rs.getTimestamp("end_time")))
                        .durationMs(rs.getLong("duration_ms"))
                        .attributesJson(rs.getString("attributes_json"))
                        .build(),
                where.paramsWithPagination(limit, offset)
        );

        return SpanLogsQueryResponse.builder()
                .totalCount(totalCount)
                .limit(limit)
                .offset(offset)
                .spans(spans)
                .build();
    }

    private static ConversationLogEntry mapLogEntry(ResultSet rs) throws SQLException {
        return ConversationLogEntry.builder()
                .eventId(rs.getString("event_id"))
                .traceId(rs.getString("trace_id"))
                .conversationId(rs.getString("conversation_id"))
                .turnSequence(rs.getInt("turn_sequence"))
                .timestamp(toInstant(rs.getTimestamp("timestamp")))
                .endTime(toInstant(rs.getTimestamp("end_time")))
                .durationMs(rs.getLong("duration_ms"))
                .channel(rs.getString("channel"))
                .finalStatus(rs.getString("final_status"))
                .model(rs.getString("model"))
                .llmCalls(rs.getInt("llm_calls"))
                .promptTokens(rs.getInt("prompt_tokens"))
                .completionTokens(rs.getInt("completion_tokens"))
                .totalTokens(rs.getInt("total_tokens"))
                .cacheReadTokens(rs.getLong("cache_read_tokens"))
                .blockedByGuardrail(rs.getInt("blocked_by_guardrail") == 1)
                .blockedPhase(rs.getString("blocked_phase"))
                .blockedRule(rs.getString("blocked_rule"))
                .guardrailChecks(rs.getInt("guardrail_checks"))
                .abortedByHuman(rs.getInt("aborted_by_human") == 1)
                .hitlMode(rs.getString("hitl_mode"))
                .hitlApproved(rs.getInt("hitl_approved"))
                .hitlDenied(rs.getInt("hitl_denied"))
                .hitlAborted(rs.getInt("hitl_aborted"))
                .toolsCalled(readToolsArray(rs))
                .userPrompt(rs.getString("user_prompt"))
                .finalResponse(rs.getString("final_response"))
                .spans(List.of())
                .build();
    }

    private static ConversationLogEntry enrichWithSpans(ConversationLogEntry entry, List<SpanView> spans) {
        return ConversationLogEntry.builder()
                .eventId(entry.eventId())
                .traceId(entry.traceId())
                .conversationId(entry.conversationId())
                .turnSequence(entry.turnSequence())
                .timestamp(entry.timestamp())
                .endTime(entry.endTime())
                .durationMs(entry.durationMs())
                .channel(entry.channel())
                .finalStatus(entry.finalStatus())
                .model(entry.model())
                .llmCalls(entry.llmCalls())
                .promptTokens(entry.promptTokens())
                .completionTokens(entry.completionTokens())
                .totalTokens(entry.totalTokens())
                .cacheReadTokens(entry.cacheReadTokens())
                .blockedByGuardrail(entry.blockedByGuardrail())
                .blockedPhase(entry.blockedPhase())
                .blockedRule(entry.blockedRule())
                .guardrailChecks(entry.guardrailChecks())
                .abortedByHuman(entry.abortedByHuman())
                .hitlMode(entry.hitlMode())
                .hitlApproved(entry.hitlApproved())
                .hitlDenied(entry.hitlDenied())
                .hitlAborted(entry.hitlAborted())
                .toolsCalled(entry.toolsCalled())
                .userPrompt(entry.userPrompt())
                .finalResponse(entry.finalResponse())
                .spans(spans)
                .build();
    }

    private static List<String> readToolsArray(ResultSet rs) throws SQLException {
        Array sqlArray = rs.getArray("tools_called");
        if (sqlArray == null) return List.of();
        Object raw = sqlArray.getArray();
        if (raw instanceof String[] strings) return List.of(strings);
        if (raw instanceof Object[] objects) {
            return Arrays.stream(objects).filter(Objects::nonNull).map(Object::toString).toList();
        }
        if (raw instanceof Collection<?> col) {
            return col.stream().filter(Objects::nonNull).map(Object::toString).toList();
        }
        return List.of();
    }

    private Map<String, List<SpanView>> findSpansByTraceIds(List<String> traceIds) {
        if (traceIds.isEmpty()) {
            return Map.of();
        }
        String placeholders = String.join(", ", Collections.nCopies(traceIds.size(), "?"));
        String spanSql = """
                SELECT trace_id, span_id, parent_span_id, span_type, name, status,
                       start_time, end_time, duration_ms, attributes_json
                FROM %s.agent_trace_spans FINAL
                WHERE trace_id IN (%s)
                ORDER BY start_time ASC
                """.formatted(this.db, placeholders);

        Map<String, List<SpanView>> grouped = new LinkedHashMap<>();
        this.jdbcTemplate.query(spanSql, rs -> {
            String tId = rs.getString("trace_id");
            grouped.computeIfAbsent(tId, ignored -> new ArrayList<>()).add(mapSpanView(rs));
        }, traceIds.toArray());
        return grouped;
    }

    private static SpanView mapSpanView(ResultSet rs) throws SQLException {
        return SpanView.builder()
                .spanId(rs.getString("span_id"))
                .parentSpanId(rs.getString("parent_span_id"))
                .spanType(rs.getString("span_type"))
                .name(rs.getString("name"))
                .status(rs.getString("status"))
                .startTime(toInstant(rs.getTimestamp("start_time")))
                .endTime(toInstant(rs.getTimestamp("end_time")))
                .durationMs(rs.getLong("duration_ms"))
                .attributesJson(rs.getString("attributes_json"))
                .build();
    }

    private static ConversationTraceView mapTraceView(ResultSet rs, List<SpanView> spans) throws SQLException {
        return ConversationTraceView.builder()
                .traceId(rs.getString("trace_id"))
                .conversationId(rs.getString("conversation_id"))
                .turnSequence(rs.getInt("turn_sequence"))
                .channel(rs.getString("channel"))
                .timestamp(toInstant(rs.getTimestamp("timestamp")))
                .durationMs(rs.getLong("duration_ms"))
                .finalStatus(rs.getString("final_status"))
                .model(rs.getString("model"))
                .promptTokens(rs.getInt("prompt_tokens"))
                .completionTokens(rs.getInt("completion_tokens"))
                .totalTokens(rs.getInt("total_tokens"))
                .blockedByGuardrail(rs.getInt("blocked_by_guardrail") == 1)
                .abortedByHuman(rs.getInt("aborted_by_human") == 1)
                .userPrompt(rs.getString("user_prompt"))
                .finalResponse(rs.getString("final_response"))
                .spans(spans)
                .build();
    }

    private static Instant toInstant(Timestamp ts) {
        return ts != null ? ts.toInstant() : null;
    }

    private static String safeText(String value, String fallback) {
        return value != null ? value : fallback;
    }

    private static String toJson(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (Exception ex) {
            return "{}";
        }
    }

    private static final class SqlFilterBuilder {

        private final StringBuilder where = new StringBuilder(" WHERE 1=1");
        private final List<Object> params = new ArrayList<>();

        SqlFilterBuilder eqIfPresent(String column, String value) {
            if (value != null && !value.isBlank()) {
                this.where.append(" AND ").append(column).append(" = ?");
                this.params.add(value.trim());
            }
            return this;
        }

        SqlFilterBuilder boolAsUInt8IfPresent(String column, Boolean value) {
            if (value != null) {
                this.where.append(" AND ").append(column).append(" = ?");
                this.params.add(value ? 1 : 0);
            }
            return this;
        }

        SqlFilterBuilder arrayHasIfPresent(String element) {
            if (element != null && !element.isBlank()) {
                this.where.append(" AND has(").append("tools_called").append(", ?)");
                this.params.add(element.trim());
            }
            return this;
        }

        SqlFilterBuilder searchPromptOrResponseIfPresent(String text) {
            if (text != null && !text.isBlank()) {
                String trimmed = text.trim();
                this.where.append(" AND (positionCaseInsensitive(user_prompt, ?) > 0")
                        .append(" OR positionCaseInsensitive(final_response, ?) > 0)");
                this.params.add(trimmed);
                this.params.add(trimmed);
            }
            return this;
        }

        SqlFilterBuilder gteIfPresent(String column, Instant value) {
            if (value != null) {
                this.where.append(" AND ").append(column).append(" >= ?");
                this.params.add(Timestamp.from(value));
            }
            return this;
        }

        SqlFilterBuilder lteIfPresent(String column, Instant value) {
            if (value != null) {
                this.where.append(" AND ").append(column).append(" <= ?");
                this.params.add(Timestamp.from(value));
            }
            return this;
        }

        String whereClause() {
            return this.where.toString();
        }

        Object[] paramsArray() {
            return this.params.toArray();
        }

        Object[] paramsWithPagination(int limit, int offset) {
            List<Object> combined = new ArrayList<>(this.params.size() + 2);
            combined.addAll(this.params);
            combined.add(limit);
            combined.add(offset);
            return combined.toArray();
        }
    }
}
