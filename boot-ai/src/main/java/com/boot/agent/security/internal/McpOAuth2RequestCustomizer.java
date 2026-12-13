package com.boot.agent.security.internal;

import com.boot.agent.security.api.ClientSecurityProperties;
import com.boot.agent.security.api.TokenProvider;
import io.modelcontextprotocol.client.transport.customizer.McpSyncHttpClientRequestCustomizer;
import io.modelcontextprotocol.common.McpTransportContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpRequest;
import java.util.Optional;

/**
 * Injects OAuth2 {@code Authorization: Bearer <token>} headers onto outbound Streamable HTTP
 * requests sent by Spring AI's MCP client to {@code boot-mcp}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class McpOAuth2RequestCustomizer implements McpSyncHttpClientRequestCustomizer {

    private final TokenProvider tokenProvider;
    private final ClientSecurityProperties properties;

    @Override
    public void customize(
            HttpRequest.Builder builder,
            String method, URI endpoint,
            String body, McpTransportContext context
    ) {
        Optional<String> token = this.tokenProvider.resolveBearerToken(this.properties.mcpRegistrationId());
        if (token.isPresent()) {
            builder.header("Authorization", "Bearer %s".formatted(token.get()));
        } else if (this.properties.requireMcpAuthToken()) {
            log.error("[SECURITY] [MCP-NO-TOKEN] Fail-closed: unable to resolve OAuth2 token for registration={}",
                    this.properties.mcpRegistrationId());
            throw new IllegalStateException("""
                    Fail-closed: unable to acquire OAuth2 Bearer token for MCP registration '%s'.\
                    """.formatted(this.properties.mcpRegistrationId()));
        }
    }
}
