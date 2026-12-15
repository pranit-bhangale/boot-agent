package com.boot.analytics;

import com.boot.analytics.shared.api.AnalyticsScopes;
import com.boot.analytics.shared.api.AnalyticsSummary;
import com.boot.analytics.shared.api.ConversationLogEntry;
import com.boot.analytics.shared.api.ConversationTraceView;
import com.boot.analytics.shared.api.ConversationTraceView.SpanView;
import com.boot.analytics.shared.api.LogsQueryRequest;
import com.boot.analytics.shared.api.LogsQueryResponse;
import com.boot.analytics.shared.api.SpanLogsQueryRequest;
import com.boot.analytics.shared.api.SpanLogsQueryResponse;
import com.boot.analytics.shared.api.SpanLogsQueryResponse.SpanLogEntry;
import com.boot.analytics.storage.api.TraceStoragePort;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AnalyticsSecurityAndQueryTests {

    private static final HttpMethod QUERY_METHOD = HttpMethod.valueOf("QUERY");

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    TraceStoragePort storage;

    @Test
    void enforcesOAuth2JwtAuthenticationAndScopeAuthorization() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/actuator/info"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/analytics/summary"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/analytics/summary")
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority("SCOPE_mcp:tools:read"),
                                new SimpleGrantedAuthority("ROLE_AGENT_CLIENT"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/analytics/summary")
                        .with(jwt().authorities(new SimpleGrantedAuthority(AnalyticsScopes.ANALYTICS_READ))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/analytics/summary")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isForbidden());

        when(storage.getSummary()).thenReturn(AnalyticsSummary.builder()
                .totalTurns(12)
                .totalTokens(1500)
                .blockedTurns(2)
                .abortedTurns(0)
                .avgDurationMs(125.5)
                .build());

        mockMvc.perform(get("/api/v1/analytics/summary")
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority(AnalyticsScopes.ANALYTICS_READ),
                                new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTurns").value(12))
                .andExpect(jsonPath("$.totalTokens").value(1500));

        mockMvc.perform(get("/api/v1/analytics/summary")
                        .with(httpBasic("test-analytics-admin", "test-analytics-password")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTurns").value(12));

        mockMvc.perform(get("/api/v1/analytics/summary")
                        .with(httpBasic("test-analytics-admin", "wrong-password")))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/analytics/summary")
                        .with(user("viewer").roles("USER")))
                .andExpect(status().isForbidden());

        when(storage.findTraceById("trace-123")).thenReturn(Optional.of(ConversationTraceView.builder()
                .traceId("trace-123")
                .conversationId("conv-1")
                .turnSequence(1)
                .timestamp(Instant.now())
                .totalTokens(52)
                .spans(List.of())
                .build()));

        mockMvc.perform(get("/api/v1/analytics/traces/trace-123")
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority(AnalyticsScopes.ANALYTICS_READ),
                                new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.traceId").value("trace-123"))
                .andExpect(jsonPath("$.totalTokens").value(52));

        mockMvc.perform(get("/"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/analytics/stream"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/analytics/stream")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/analytics/stream")
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority(AnalyticsScopes.ANALYTICS_READ),
                                new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk());
    }

    @Test
    void supportsCustomHttpQueryMethodForDatabaseLogsAndSpans() throws Exception {
        mockMvc.perform(request(QUERY_METHOD, URI.create("/api/v1/analytics/logs")))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(request(QUERY_METHOD, URI.create("/api/v1/analytics/logs"))
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_mcp:tools:read"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/analytics/logs")
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority(AnalyticsScopes.ANALYTICS_READ),
                                new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string(HttpHeaders.ALLOW, containsString("QUERY")));

        mockMvc.perform(post("/api/v1/analytics/logs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority(AnalyticsScopes.ANALYTICS_READ),
                                new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string(HttpHeaders.ALLOW, containsString("QUERY")));

        Instant now = Instant.parse("2026-12-08T16:10:00Z");
        LogsQueryResponse response = LogsQueryResponse.builder()
                .totalCount(1)
                .limit(25)
                .offset(0)
                .logs(List.of(ConversationLogEntry.builder()
                        .eventId("evt-99")
                        .traceId("trace-99")
                        .conversationId("conv-logs-1")
                        .turnSequence(1)
                        .timestamp(now)
                        .endTime(now.plusMillis(310))
                        .durationMs(310)
                        .channel("REST")
                        .finalStatus("COMPLETED")
                        .model("gpt-4o-mini")
                        .llmCalls(1)
                        .promptTokens(40)
                        .completionTokens(20)
                        .totalTokens(60)
                        .guardrailChecks(2)
                        .hitlMode("STRICT")
                        .toolsCalled(List.of("weather-forecast"))
                        .userPrompt("Check disk health")
                        .finalResponse("Disk health is OK")
                        .spans(List.of(SpanView.builder()
                                .spanId("span-1")
                                .spanType("CHAT_TURN")
                                .name("chat-turn")
                                .status("COMPLETED")
                                .durationMs(310)
                                .attributesJson("{}")
                                .build()))
                        .build()))
                .build();

        when(storage.queryLogs(argThat((LogsQueryRequest req) ->
                req != null
                        && "conv-logs-1".equals(req.conversationId())
                        && req.resolvedIncludeSpans()
                        && req.resolvedLimit() == 25)))
                .thenReturn(response);

        mockMvc.perform(request(QUERY_METHOD, URI.create("/api/v1/analytics/logs"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "conversationId": "conv-logs-1",
                                  "includeSpans": true,
                                  "limit": 25
                                }
                                """)
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority(AnalyticsScopes.ANALYTICS_READ),
                                new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(1))
                .andExpect(jsonPath("$.limit").value(25))
                .andExpect(jsonPath("$.logs[0].traceId").value("trace-99"))
                .andExpect(jsonPath("$.logs[0].toolsCalled[0]").value("weather-forecast"))
                .andExpect(jsonPath("$.logs[0].spans[0].spanType").value("CHAT_TURN"));

        when(storage.queryLogs(argThat((LogsQueryRequest req) ->
                req != null && req.conversationId() == null && req.resolvedLimit() == 50)))
                .thenReturn(LogsQueryResponse.builder()
                        .totalCount(0)
                        .limit(50)
                        .offset(0)
                        .logs(List.of())
                        .build());

        mockMvc.perform(request(QUERY_METHOD, URI.create("/api/v1/analytics/logs"))
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority(AnalyticsScopes.ANALYTICS_READ),
                                new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(0))
                .andExpect(jsonPath("$.limit").value(50));

        mockMvc.perform(request(QUERY_METHOD, URI.create("/api/v1/analytics/logs"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "conversationId": "bad id; DROP TABLE"
                                }
                                """)
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority(AnalyticsScopes.ANALYTICS_READ),
                                new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isBadRequest());

        when(storage.querySpanLogs(argThat((SpanLogsQueryRequest req) ->
                req != null && "TOOL_EXECUTION".equals(req.spanType()))))
                .thenReturn(SpanLogsQueryResponse.builder()
                        .totalCount(1)
                        .limit(50)
                        .offset(0)
                        .spans(List.of(SpanLogEntry.builder()
                                .traceId("trace-99")
                                .spanId("span-tool-1")
                                .parentSpanId("span-1")
                                .conversationId("conv-logs-1")
                                .spanType("TOOL_EXECUTION")
                                .name("weather-forecast")
                                .status("COMPLETED")
                                .durationMs(45)
                                .attributesJson("{\"tool\":\"weather-forecast\"}")
                                .build()))
                        .build());

        mockMvc.perform(request(QUERY_METHOD, URI.create("/api/v1/analytics/logs/spans"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "spanType": "TOOL_EXECUTION"
                                }
                                """)
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority(AnalyticsScopes.ANALYTICS_READ),
                                new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(1))
                .andExpect(jsonPath("$.spans[0].name").value("weather-forecast"));
    }
}
