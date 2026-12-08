package com.boot.analytics.storage.internal;

import com.boot.analytics.shared.api.AnalyticsProperties;
import com.boot.analytics.shared.api.ConversationLogEntry;
import com.boot.analytics.shared.api.ConversationTraceMessage;
import com.boot.analytics.shared.api.ConversationTraceMessage.TraceSpanItem;
import com.boot.analytics.shared.api.LogsQueryRequest;
import com.boot.analytics.shared.api.LogsQueryResponse;
import com.boot.analytics.shared.api.SpanLogsQueryRequest;
import com.boot.analytics.shared.api.SpanLogsQueryResponse;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.core.RowMapper;

import java.sql.Array;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ClickHouseTraceRepositoryTests {

    @Test
    @SuppressWarnings("unchecked")
    void queryLogsBuildsParameterizedClickHouseSqlAndReturnsEntries() throws Exception {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        ClickHouseSchemaInitializer schemaInitializer = mock(ClickHouseSchemaInitializer.class);
        ClickHouseTraceRepository repository = new ClickHouseTraceRepository(jdbcTemplate, schemaInitializer, defaultProps());

        when(jdbcTemplate.queryForObject(
                argThatContains("SELECT count() FROM boot_analytics.agent_conversation_turns FINAL"),
                eq(Long.class),
                eq("conv-1"), eq("system-diagnostics"), eq("cpu"), eq("cpu")
        )).thenReturn(1L);

        Timestamp ts = Timestamp.from(Instant.parse("2026-12-08T16:20:00Z"));
        Array toolsArray = mock(Array.class);
        when(toolsArray.getArray()).thenReturn(new String[]{"system-diagnostics"});

        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("event_id")).thenReturn("evt-1");
        when(rs.getString("trace_id")).thenReturn("trace-1");
        when(rs.getString("conversation_id")).thenReturn("conv-1");
        when(rs.getInt("turn_sequence")).thenReturn(1);
        when(rs.getTimestamp("timestamp")).thenReturn(ts);
        when(rs.getTimestamp("end_time")).thenReturn(ts);
        when(rs.getLong("duration_ms")).thenReturn(200L);
        when(rs.getString("channel")).thenReturn("REST");
        when(rs.getString("final_status")).thenReturn("COMPLETED");
        when(rs.getString("model")).thenReturn("mock-llm");
        when(rs.getInt("llm_calls")).thenReturn(1);
        when(rs.getInt("prompt_tokens")).thenReturn(10);
        when(rs.getInt("completion_tokens")).thenReturn(15);
        when(rs.getInt("total_tokens")).thenReturn(25);
        when(rs.getLong("cache_read_tokens")).thenReturn(0L);
        when(rs.getInt("blocked_by_guardrail")).thenReturn(0);
        when(rs.getString("blocked_phase")).thenReturn(null);
        when(rs.getString("blocked_rule")).thenReturn(null);
        when(rs.getInt("guardrail_checks")).thenReturn(2);
        when(rs.getInt("aborted_by_human")).thenReturn(0);
        when(rs.getString("hitl_mode")).thenReturn("STRICT");
        when(rs.getInt("hitl_approved")).thenReturn(1);
        when(rs.getInt("hitl_denied")).thenReturn(0);
        when(rs.getInt("hitl_aborted")).thenReturn(0);
        when(rs.getArray("tools_called")).thenReturn(toolsArray);
        when(rs.getString("user_prompt")).thenReturn("Check cpu");
        when(rs.getString("final_response")).thenReturn("CPU normal");

        when(jdbcTemplate.query(
                argThatContains("FROM boot_analytics.agent_conversation_turns FINAL"),
                any(RowMapper.class),
                eq("conv-1"), eq("system-diagnostics"), eq("cpu"), eq("cpu"), eq(20), eq(0)
        )).thenAnswer(invocation -> {
            RowMapper<ConversationLogEntry> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(rs, 0));
        });

        LogsQueryResponse response = repository.queryLogs(LogsQueryRequest.builder()
                .conversationId("conv-1")
                .toolName("system-diagnostics")
                .searchText("cpu")
                .limit(20)
                .offset(0)
                .build());

        assertThat(response.totalCount()).isEqualTo(1L);
        assertThat(response.logs()).hasSize(1);
        assertThat(response.logs().getFirst().traceId()).isEqualTo("trace-1");
        assertThat(response.logs().getFirst().toolsCalled()).containsExactly("system-diagnostics");
    }

    @Test
    @SuppressWarnings("unchecked")
    void querySpanLogsQueriesClickHouseSpanTable() throws Exception {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        ClickHouseSchemaInitializer schemaInitializer = mock(ClickHouseSchemaInitializer.class);
        ClickHouseTraceRepository repository = new ClickHouseTraceRepository(jdbcTemplate, schemaInitializer, defaultProps());

        when(jdbcTemplate.queryForObject(
                argThatContains("SELECT count() FROM boot_analytics.agent_trace_spans FINAL"),
                eq(Long.class),
                eq("TOOL_EXECUTION")
        )).thenReturn(1L);

        Timestamp ts = Timestamp.from(Instant.parse("2026-12-08T16:20:00Z"));
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("trace_id")).thenReturn("trace-1");
        when(rs.getString("span_id")).thenReturn("span-1");
        when(rs.getString("parent_span_id")).thenReturn(null);
        when(rs.getString("conversation_id")).thenReturn("conv-1");
        when(rs.getString("span_type")).thenReturn("TOOL_EXECUTION");
        when(rs.getString("name")).thenReturn("system-diagnostics");
        when(rs.getString("status")).thenReturn("COMPLETED");
        when(rs.getTimestamp("start_time")).thenReturn(ts);
        when(rs.getTimestamp("end_time")).thenReturn(ts);
        when(rs.getLong("duration_ms")).thenReturn(35L);
        when(rs.getString("attributes_json")).thenReturn("{\"tool\":\"system-diagnostics\"}");

        when(jdbcTemplate.query(
                argThatContains("FROM boot_analytics.agent_trace_spans FINAL"),
                any(RowMapper.class),
                eq("TOOL_EXECUTION"), eq(50), eq(0)
        )).thenAnswer(invocation -> {
            RowMapper<SpanLogsQueryResponse.SpanLogEntry> mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(rs, 0));
        });

        SpanLogsQueryResponse result = repository.querySpanLogs(SpanLogsQueryRequest.builder()
                .spanType("TOOL_EXECUTION")
                .build());

        assertThat(result.totalCount()).isEqualTo(1L);
        assertThat(result.spans()).hasSize(1);
        assertThat(result.spans().getFirst().name()).isEqualTo("system-diagnostics");
    }

    @Test
    void saveTracePersistsTurnAndBatchesSpansViaBatchPreparedStatementSetter() throws Exception {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        ClickHouseSchemaInitializer schemaInitializer = mock(ClickHouseSchemaInitializer.class);
        ClickHouseTraceRepository repository = new ClickHouseTraceRepository(jdbcTemplate, schemaInitializer, defaultProps());

        Instant now = Instant.parse("2026-12-08T16:30:00Z");
        ConversationTraceMessage trace = ConversationTraceMessage.builder()
                .eventId("evt-batch-1")
                .traceId("trace-batch-1")
                .conversationId("conv-batch-1")
                .turnSequence(1)
                .timestamp(now)
                .endTime(now.plusMillis(120))
                .durationMs(120)
                .userPrompt("ping")
                .finalResponse("pong")
                .toolsCalled(List.of("system-diagnostics"))
                .spans(List.of(
                        TraceSpanItem.builder()
                                .spanId("span-1")
                                .parentSpanId(null)
                                .spanType("CHAT_TURN")
                                .name("chat-turn")
                                .status("COMPLETED")
                                .startTime(now)
                                .endTime(now.plusMillis(120))
                                .durationMs(120)
                                .attributes(Map.of("channel", "REST"))
                                .build()
                ))
                .build();

        repository.saveTrace(trace);

        verify(jdbcTemplate).update(any(PreparedStatementCreator.class));
        ArgumentCaptor<BatchPreparedStatementSetter> setterCaptor =
                ArgumentCaptor.forClass(BatchPreparedStatementSetter.class);
        verify(jdbcTemplate).batchUpdate(
                argThatContains("INSERT INTO boot_analytics.agent_trace_spans"),
                setterCaptor.capture()
        );
        BatchPreparedStatementSetter setter = setterCaptor.getValue();
        assertThat(setter.getBatchSize()).isEqualTo(1);
        PreparedStatement ps = mock(PreparedStatement.class);
        setter.setValues(ps, 0);
        verify(ps).setString(1, "trace-batch-1");
        verify(ps).setString(2, "span-1");
        verify(ps).setString(5, "CHAT_TURN");
        verify(ps).setLong(10, 120L);
    }

    private static AnalyticsProperties defaultProps() {
        return new AnalyticsProperties(
                new AnalyticsProperties.KafkaSpec("boot.agent.conversation.traces", false),
                new AnalyticsProperties.ClickHouseSpec("boot_analytics", false)
        );
    }

    private static String argThatContains(String fragment) {
        return Mockito.argThat((String sql) -> sql != null && sql.contains(fragment));
    }
}
