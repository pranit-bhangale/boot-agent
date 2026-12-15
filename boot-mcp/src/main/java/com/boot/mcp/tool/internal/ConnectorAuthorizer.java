package com.boot.mcp.tool.internal;

import com.boot.mcp.connector.api.ConnectorMetadata;
import com.boot.mcp.connector.api.ConnectorMetadata.RiskLevel;
import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.shared.api.McpScopes;
import com.boot.mcp.tool.api.ToolExecutionEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

/**
 * Shared authorization enforcer verifying connector-level OAuth2 scopes and elevated-risk requirements
 * uniformly across both generic and strongly-typed MCP tool adapters.
 */
@Component
@RequiredArgsConstructor
class ConnectorAuthorizer {

    private final ApplicationEventPublisher events;

    void authorize(String toolName, ConnectorMetadata metadata, CallerContext caller) {
        String requiredScope = metadata.requiredScope();
        if (requiredScope != null && !requiredScope.isBlank() && !caller.hasScope(requiredScope)) {
            this.events.publishEvent(ToolExecutionEvent.of(toolName, metadata.id(), caller.subject(), "DENIED", 0L));
            throw new AccessDeniedException("""
                    Missing required scope '%s' for connector %s\
                    """.formatted(requiredScope, metadata.id()));
        }
        if (metadata.riskLevel() == RiskLevel.ELEVATED && !caller.hasScope(McpScopes.TOOLS_WRITE)) {
            this.events.publishEvent(ToolExecutionEvent.of(toolName, metadata.id(), caller.subject(), "DENIED", 0L));
            throw new AccessDeniedException("""
                    Elevated connector '%s' requires %s\
                    """.formatted(metadata.id(), McpScopes.TOOLS_WRITE));
        }
    }
}
