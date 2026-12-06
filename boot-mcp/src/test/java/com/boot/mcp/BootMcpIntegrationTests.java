package com.boot.mcp;

import com.boot.mcp.connector.api.ConnectorRegistry;
import com.boot.mcp.connector.api.DiagnosticContracts.DiagnosticQuery;
import com.boot.mcp.connector.api.DiagnosticContracts.DiagnosticReport;
import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.shared.api.McpEnvelope;
import com.boot.mcp.shared.api.McpScopes;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class BootMcpIntegrationTests {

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
                .andExpect(status().isOk());
    }

    @Test
    void systemDiagnosticsConnectorExecutesParallelProbesOnVirtualThreads() {
        var connector = connectorRegistry
                .findCapability("system-diagnostics", DiagnosticQuery.class, DiagnosticReport.class)
                .orElseThrow();
        CallerContext caller = new CallerContext(
                "client-agent", "client-agent", "default",
                Set.of(McpScopes.TOOLS_EXECUTE), Set.of("ROLE_AGENT_CLIENT"), true
        );

        McpEnvelope<DiagnosticReport> envelope = connector
                .executeAsync(new DiagnosticQuery("all", true), caller)
                .join();

        assertThat(envelope.status()).isEqualTo(McpEnvelope.Status.SUCCESS);
        assertThat(envelope.data().runtimeThreadType()).isEqualTo("virtual-thread");
        assertThat(envelope.data().probes()).hasSize(3);
    }
}
