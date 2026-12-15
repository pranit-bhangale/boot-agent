package com.boot.mcp;

import com.boot.mcp.connector.api.ConnectorRegistry;
import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.shared.api.CalculationSupport.CalculationRequest;
import com.boot.mcp.shared.api.CalculationSupport.CalculationResult;
import com.boot.mcp.shared.api.McpEnvelope;
import com.boot.mcp.shared.api.McpScopes;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BootMcpIntegrationTests {

    private static HttpServer weatherStubServer;

    @BeforeAll
    static void startWeatherStub() throws IOException {
        weatherStubServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        weatherStubServer.createContext("/geo", exchange -> {
            String body = """
                    {"results":[{"name":"Bengaluru","country":"India","latitude":12.9716,"longitude":77.5946}]}
                    """;
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        weatherStubServer.createContext("/forecast", exchange -> {
            String body = """
                    {
                      "current":{"temperature_2m":24.5,"relative_humidity_2m":68,"wind_speed_10m":12.4,"weather_code":2},
                      "daily":{
                        "time":["2026-12-15","2026-12-16"],
                        "temperature_2m_max":[27.0,28.1],
                        "temperature_2m_min":[18.2,18.5],
                        "precipitation_sum":[0.0,1.2],
                        "weather_code":[2,61]
                      }
                    }
                    """;
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        weatherStubServer.start();
    }

    @AfterAll
    static void stopWeatherStub() {
        if (weatherStubServer != null) {
            weatherStubServer.stop(0);
        }
    }

    @DynamicPropertySource
    static void registerWeatherProps(DynamicPropertyRegistry registry) {
        registry.add("boot.mcp.weather.geocoding-base-url",
                () -> "http://127.0.0.1:" + weatherStubServer.getAddress().getPort() + "/geo");
        registry.add("boot.mcp.weather.forecast-base-url",
                () -> "http://127.0.0.1:" + weatherStubServer.getAddress().getPort() + "/forecast");
    }

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ConnectorRegistry connectorRegistry;

    @Test
    void mcpEndpointRejectsUnauthenticatedRequestsAndAcceptsValidJwt() throws Exception {
        String initializeJson = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-03-26\",\"capabilities\":{},\"clientInfo\":{\"name\":\"test\",\"version\":\"1.0\"}}}";

        mockMvc.perform(post("/mcp")
                        .contentType("application/json")
                        .content(initializeJson))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/mcp")
                        .with(jwt().authorities(new SimpleGrantedAuthority(McpScopes.TOOLS_EXECUTE)))
                        .contentType("application/json")
                        .accept("application/json", "text/event-stream")
                        .content(initializeJson))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/mcp")
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority("ROLE_AGENT_CLIENT"),
                                new SimpleGrantedAuthority(McpScopes.TOOLS_EXECUTE)))
                        .contentType("application/json")
                        .accept("application/json", "text/event-stream")
                        .content(initializeJson))
                .andExpect(status().isOk());
    }

    @Test
    void mcpToolCallEnforcesMethodLevelScopeAuthorization() throws Exception {
        String initializeJson = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-03-26\",\"capabilities\":{},\"clientInfo\":{\"name\":\"test\",\"version\":\"1.0\"}}}";
        var initResult = mockMvc.perform(post("/mcp")
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority("ROLE_AGENT_CLIENT"),
                                new SimpleGrantedAuthority(McpScopes.TOOLS_EXECUTE)))
                        .contentType("application/json")
                        .accept("application/json", "text/event-stream")
                        .content(initializeJson))
                .andExpect(status().isOk())
                .andReturn();

        String sessionId = initResult.getResponse().getHeader("Mcp-Session-Id");
        assertThat(sessionId).isNotBlank();

        String callCalcJson = """
                {"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"calculate","arguments":{"expression":"(10 + 5) * 2"}}}
                """;

        // JWT missing SCOPE_mcp:tools:execute -> denied by @PreAuthorize
        var deniedPending = mockMvc.perform(post("/mcp")
                        .header("Mcp-Session-Id", sessionId)
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority("ROLE_AGENT_CLIENT"),
                                new SimpleGrantedAuthority(McpScopes.RESOURCES_READ)))
                        .contentType("application/json")
                        .accept("application/json", "text/event-stream")
                        .content(callCalcJson))
                .andExpect(request().asyncStarted())
                .andReturn();
        String deniedBody = mockMvc.perform(asyncDispatch(deniedPending))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(deniedBody).contains("Access Denied").contains("\"isError\":true");

        // JWT with ROLE_AGENT_CLIENT + SCOPE_mcp:tools:execute -> succeeds
        var allowedPending = mockMvc.perform(post("/mcp")
                        .header("Mcp-Session-Id", sessionId)
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority("ROLE_AGENT_CLIENT"),
                                new SimpleGrantedAuthority(McpScopes.TOOLS_EXECUTE)))
                        .contentType("application/json")
                        .accept("application/json", "text/event-stream")
                        .content(callCalcJson))
                .andExpect(request().asyncStarted())
                .andReturn();
        String allowedBody = mockMvc.perform(asyncDispatch(allowedPending))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(allowedBody).contains("\"isError\":false").contains("SUCCESS").contains("\\\"formattedResult\\\":\\\"30\\\"");
    }

    @Test
    void connectorRegistryDiscoversExactWeatherAndCalculationCapabilities() {
        assertThat(connectorRegistry.listCapabilities()).hasSize(2);
        assertThat(connectorRegistry.listResources()).hasSize(2);
        assertThat(connectorRegistry.listPrompts()).hasSize(2);

        var calcConnector = connectorRegistry
                .findCapability("calculate", CalculationRequest.class, CalculationResult.class)
                .orElseThrow();
        CallerContext caller = new CallerContext(
                "boot-ai", "boot-ai", "default",
                Set.of(McpScopes.TOOLS_EXECUTE), Set.of("ROLE_AGENT_CLIENT"), true
        );

        McpEnvelope<CalculationResult> envelope = calcConnector
                .executeAsync(new CalculationRequest("sqrt(144) + 8 * 2", 2), caller)
                .join();

        assertThat(envelope.status()).isEqualTo(McpEnvelope.Status.SUCCESS);
        assertThat(envelope.data().formattedResult()).isEqualTo("28");
    }

    @Test
    void weatherAndCalculationToolsResourcesAndPromptsWorkEndToEnd() throws Exception {
        String initializeJson = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-03-26\",\"capabilities\":{},\"clientInfo\":{\"name\":\"test\",\"version\":\"1.0\"}}}";
        var initResult = mockMvc.perform(post("/mcp")
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority("ROLE_AGENT_CLIENT"),
                                new SimpleGrantedAuthority(McpScopes.TOOLS_READ),
                                new SimpleGrantedAuthority(McpScopes.TOOLS_EXECUTE),
                                new SimpleGrantedAuthority(McpScopes.RESOURCES_READ),
                                new SimpleGrantedAuthority(McpScopes.PROMPTS_READ)))
                        .contentType("application/json")
                        .accept("application/json", "text/event-stream")
                        .content(initializeJson))
                .andExpect(status().isOk())
                .andReturn();

        String sessionId = initResult.getResponse().getHeader("Mcp-Session-Id");
        assertThat(sessionId).isNotBlank();

        // Verify exact 2 tools registered
        String toolsListBody = performMcpCall(sessionId, """
                {"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}
                """);
        assertThat(toolsListBody)
                .contains("weather-forecast")
                .contains("calculate")
                .doesNotContain("static-service-catalog")
                .doesNotContain("system-diagnostics")
                .doesNotContain("dispatch-status-alert")
                .doesNotContain("list-connectors")
                .doesNotContain("invoke-connector")
                .doesNotContain("riskLevel")
                .doesNotContain("requiredScope")
                .doesNotContain("SCOPE_mcp:");

        // 1. Weather HttpClient tool
        String weatherBody = performMcpCall(sessionId, """
                {"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"weather-forecast","arguments":{"city":"Bengaluru","forecastDays":2}}}
                """);
        assertThat(weatherBody).contains("\"isError\":false").contains("open-meteo").contains("24.5");

        // 2. Calculation tool (execution)
        String calcBody = performMcpCall(sessionId, """
                {"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"calculate","arguments":{"expression":"(25.5 * 4) + sqrt(81)","precision":2}}}
                """);
        assertThat(calcBody).contains("\"isError\":false").contains("111");

        // 3. Weather & Calculation resources (history includes calculate result)
        String cityWeatherResBody = performMcpCall(sessionId, """
                {"jsonrpc":"2.0","id":5,"method":"resources/read","params":{"uri":"boot://weather/cities/Bengaluru"}}
                """);
        assertThat(cityWeatherResBody).contains("Partly cloudy").contains("24.5");

        String calcFormulasResBody = performMcpCall(sessionId, """
                {"jsonrpc":"2.0","id":6,"method":"resources/read","params":{"uri":"boot://calculation/formulas"}}
                """);
        assertThat(calcFormulasResBody)
                .contains("sqrt(x)")
                .contains("(25.5 * 4) + sqrt(81)")
                .doesNotContain("riskLevel")
                .doesNotContain("SCOPE_mcp:");

        // 4. Weather & Calculation prompts
        String weatherPromptBody = performMcpCall(sessionId, """
                {"jsonrpc":"2.0","id":7,"method":"prompts/get","params":{"name":"weather-brief","arguments":{"city":"Bengaluru","days":"2"}}}
                """);
        assertThat(weatherPromptBody).contains("weather-forecast").contains("Bengaluru");

        String calcPromptBody = performMcpCall(sessionId, """
                {"jsonrpc":"2.0","id":8,"method":"prompts/get","params":{"name":"calculation-brief","arguments":{"expression":"12 * 8","precision":"2"}}}
                """);
        assertThat(calcPromptBody).contains("calculate").contains("12 * 8");
    }

    private String performMcpCall(String sessionId, String jsonBody) throws Exception {
        var pending = mockMvc.perform(post("/mcp")
                        .header("Mcp-Session-Id", sessionId)
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority("ROLE_AGENT_CLIENT"),
                                new SimpleGrantedAuthority(McpScopes.TOOLS_READ),
                                new SimpleGrantedAuthority(McpScopes.TOOLS_EXECUTE),
                                new SimpleGrantedAuthority(McpScopes.RESOURCES_READ),
                                new SimpleGrantedAuthority(McpScopes.PROMPTS_READ)))
                        .contentType("application/json")
                        .accept("application/json", "text/event-stream")
                        .content(jsonBody))
                .andExpect(request().asyncStarted())
                .andReturn();
        return mockMvc.perform(asyncDispatch(pending))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }
}
