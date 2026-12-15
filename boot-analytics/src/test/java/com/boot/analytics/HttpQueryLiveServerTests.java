package com.boot.analytics;

import com.boot.analytics.shared.api.ConversationLogEntry;
import com.boot.analytics.shared.api.LogsQueryRequest;
import com.boot.analytics.shared.api.LogsQueryResponse;
import com.boot.analytics.storage.api.TraceStoragePort;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * End-to-end live embedded Tomcat verification proving real HTTP {@code QUERY} requests with
 * JSON bodies pass through Tomcat, Spring Security {@code StrictHttpFirewall}, JWT authentication,
 * and {@code HttpQueryRequestMappingHandlerMapping}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class HttpQueryLiveServerTests {

    @LocalServerPort
    int port;

    @MockitoBean
    JwtDecoder jwtDecoder;

    @MockitoBean
    TraceStoragePort storage;

    @Test
    void realHttpQueryRequestOverEmbeddedTomcatReturnsDatabaseLogs() throws Exception {
        Jwt jwt = Jwt.withTokenValue("live-token")
                .header("alg", "RS256")
                .subject("analytics-admin")
                .audience(List.of("boot-analytics"))
                .claim("azp", "analytics-admin")
                .claim("client_id", "analytics-admin")
                .claim("roles", List.of("ADMIN"))
                .claim("scope", "analytics:read")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        when(this.jwtDecoder.decode("live-token")).thenReturn(jwt);

        when(this.storage.queryLogs(any(LogsQueryRequest.class))).thenReturn(
                LogsQueryResponse.builder()
                        .totalCount(1)
                        .limit(10)
                        .offset(0)
                        .logs(List.of(ConversationLogEntry.builder()
                                .eventId("evt-live")
                                .traceId("trace-live-1")
                                .conversationId("conv-live-1")
                                .turnSequence(1)
                                .timestamp(Instant.parse("2026-12-08T16:15:00Z"))
                                .finalStatus("COMPLETED")
                                .model("mock-llm")
                                .totalTokens(42)
                                .userPrompt("Hello analytics")
                                .finalResponse("Hi there")
                                .build()))
                        .build()
        );

        HttpClient client = HttpClient.newHttpClient();
        HttpRequest queryRequest = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + this.port + "/api/v1/analytics/logs"))
                .header(HttpHeaders.AUTHORIZATION, "Bearer live-token")
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .method("QUERY", HttpRequest.BodyPublishers.ofString("""
                        {
                          "conversationId": "conv-live-1",
                          "limit": 10
                        }
                        """))
                .build();

        HttpResponse<String> response = client.send(queryRequest, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("trace-live-1").contains("Hello analytics");

        HttpRequest wrongVerb = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + this.port + "/api/v1/analytics/logs"))
                .header(HttpHeaders.AUTHORIZATION, "Bearer live-token")
                .GET()
                .build();
        HttpResponse<String> wrongVerbResponse = client.send(wrongVerb, HttpResponse.BodyHandlers.ofString());
        assertThat(wrongVerbResponse.statusCode()).isEqualTo(405);
        assertThat(wrongVerbResponse.headers().firstValue(HttpHeaders.ALLOW).orElse("")).contains("QUERY");
    }
}
