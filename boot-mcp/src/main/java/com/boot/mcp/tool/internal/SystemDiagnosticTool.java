package com.boot.mcp.tool.internal;

import com.boot.mcp.connector.api.CapabilityConnector;
import com.boot.mcp.connector.api.ConnectorRegistry;
import com.boot.mcp.connector.api.DiagnosticContracts.DiagnosticQuery;
import com.boot.mcp.connector.api.DiagnosticContracts.DiagnosticReport;
import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.security.api.CallerContextResolver;
import com.boot.mcp.shared.api.JsonSupport;
import com.boot.mcp.shared.api.McpEnvelope;
import com.boot.mcp.shared.api.McpScopes;
import com.boot.mcp.tool.api.ToolExecutionEvent;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.ai.mcp.annotation.context.McpSyncRequestContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

/**
 * Strongly-typed {@code @McpTool} adapter for runtime system diagnostics.
 */
@Component
class SystemDiagnosticTool {

    private final ConnectorRegistry connectorRegistry;
    private final CallerContextResolver callerResolver;
    private final ConnectorAuthorizer authorizer;
    private final ApplicationEventPublisher events;

    SystemDiagnosticTool(
            ConnectorRegistry connectorRegistry,
            CallerContextResolver callerResolver,
            ConnectorAuthorizer authorizer,
            ApplicationEventPublisher events
    ) {
        this.connectorRegistry = connectorRegistry;
        this.callerResolver = callerResolver;
        this.authorizer = authorizer;
        this.events = events;
    }

    @PreAuthorize("hasRole('AGENT_CLIENT') and hasAuthority('" + McpScopes.TOOLS_EXECUTE + "')")
    @McpTool(
            name = "system-diagnostics",
            title = "System Diagnostics",
            description = "Runs parallel JVM, memory, and virtual-thread diagnostic probes on boot-mcp.",
            annotations = @McpAnnotations(
                    title = "System Diagnostics",
                    readOnlyHint = true,
                    destructiveHint = false,
                    idempotentHint = true,
                    openWorldHint = false
            )
    )
    String runSystemDiagnostics(
            @McpToolParam(
                    description = "Diagnostic scope (e.g. 'all', 'runtime', 'memory', 'threads')",
                    required = false
            ) String scope,
            @McpToolParam(
                    description = "Whether to execute multiple probes in parallel using virtual threads",
                    required = false
            ) Boolean includeParallelProbes,
            McpSyncRequestContext context
    ) {
        long start = System.currentTimeMillis();
        CallerContext caller = this.callerResolver.resolveCurrent();
        if (context != null) {
            context.info("Executing system-diagnostics for caller=%s".formatted(caller.subject()));
        }

        CapabilityConnector<DiagnosticQuery, DiagnosticReport> connector = this.connectorRegistry
                .findCapability("system-diagnostics", DiagnosticQuery.class, DiagnosticReport.class)
                .orElseThrow(() -> new IllegalStateException("Connector 'system-diagnostics' not registered"));
        this.authorizer.authorize("system-diagnostics", connector.metadata(), caller);

        DiagnosticQuery query = new DiagnosticQuery(scope, includeParallelProbes == null || includeParallelProbes);
        McpEnvelope<DiagnosticReport> envelope = connector.executeAsync(query, caller).join();

        long durationMs = System.currentTimeMillis() - start;
        this.events.publishEvent(ToolExecutionEvent.of(
                "system-diagnostics", "system-diagnostics", caller.subject(), envelope.status().name(), durationMs
        ));
        return JsonSupport.toJson(envelope);
    }
}
