package com.boot.mcp.tool.internal;

import com.boot.mcp.connector.api.CapabilityConnector;
import com.boot.mcp.connector.api.ConnectorMetadata;
import com.boot.mcp.connector.api.ConnectorMetadata.RiskLevel;
import com.boot.mcp.connector.api.ConnectorRegistry;
import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.security.api.CallerContextResolver;
import com.boot.mcp.shared.api.ConnectorException;
import com.boot.mcp.shared.api.ConnectorException.ErrorCode;
import com.boot.mcp.shared.api.ExecutionMeta;
import com.boot.mcp.shared.api.JsonSupport;
import com.boot.mcp.shared.api.McpEnvelope;
import com.boot.mcp.shared.api.McpScopes;
import com.boot.mcp.tool.api.ToolExecutionEvent;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Generic connector discovery and dispatch {@code @McpTool} adapters enabling uniform
 * invocation of any registered {@link CapabilityConnector} by ID and typed JSON payload.
 */
@Component
class ConnectorDispatchTools {

    private final ConnectorRegistry registry;
    private final CallerContextResolver callerResolver;
    private final ApplicationEventPublisher events;
    private final Validator validator;

    ConnectorDispatchTools(
            ConnectorRegistry registry,
            CallerContextResolver callerResolver,
            ApplicationEventPublisher events,
            Validator validator
    ) {
        this.registry = registry;
        this.callerResolver = callerResolver;
        this.events = events;
        this.validator = validator;
    }

    @PreAuthorize("hasAuthority('" + McpScopes.TOOLS_READ + "')")
    @McpTool(
            name = "list-connectors",
            title = "List Registered Connectors",
            description = "Lists all registered generic CapabilityConnectors, their categories, risk levels, and required scopes.",
            annotations = @McpAnnotations(
                    title = "List Registered Connectors",
                    readOnlyHint = true,
                    destructiveHint = false,
                    idempotentHint = true,
                    openWorldHint = false
            )
    )
    String listConnectors(
            @McpToolParam(description = "Optional category filter", required = false) String category
    ) {
        CallerContext caller = this.callerResolver.resolveCurrent();
        List<ConnectorMetadata> items = this.registry.listCapabilities().stream()
                .filter(m -> category == null || category.isBlank() || m.category().equalsIgnoreCase(category.trim()))
                .toList();
        this.events.publishEvent(ToolExecutionEvent.of("list-connectors", "registry", caller.subject(), "SUCCESS", 0L));
        return JsonSupport.toJson(McpEnvelope.success("connector-registry", items.size(), items,
                ExecutionMeta.of("", "connector-registry", 0L, false)));
    }

    @PreAuthorize("hasAuthority('" + McpScopes.TOOLS_EXECUTE + "')")
    @McpTool(
            name = "invoke-connector",
            title = "Invoke Generic Connector",
            description = "Dispatches a JSON payload to any registered CapabilityConnector by its connectorId, enforcing its declared OAuth2 scope.",
            annotations = @McpAnnotations(
                    title = "Invoke Generic Connector",
                    readOnlyHint = false,
                    destructiveHint = true,
                    idempotentHint = false,
                    openWorldHint = true
            )
    )
    String invokeConnector(
            @McpToolParam(description = "Unique ID of the target CapabilityConnector", required = true) String connectorId,
            @McpToolParam(description = "Key-value JSON arguments matching the connector's request type", required = false)
            Map<String, Object> arguments
    ) {
        long start = System.currentTimeMillis();
        CallerContext caller = this.callerResolver.resolveCurrent();
        CapabilityConnector<?, ?> connector = this.registry.findCapability(connectorId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown connectorId: " + connectorId));

        String requiredScope = connector.metadata().requiredScope();
        if (requiredScope != null && !requiredScope.isBlank() && !caller.hasScope(requiredScope)) {
            this.events.publishEvent(ToolExecutionEvent.of("invoke-connector", connectorId, caller.subject(), "DENIED", 0L));
            throw new AccessDeniedException("Missing required scope '" + requiredScope + "' for connector " + connectorId);
        }
        if (connector.metadata().riskLevel() == RiskLevel.ELEVATED && !caller.hasScope(McpScopes.TOOLS_WRITE)) {
            this.events.publishEvent(ToolExecutionEvent.of("invoke-connector", connectorId, caller.subject(), "DENIED", 0L));
            throw new AccessDeniedException("Elevated connector '" + connectorId + "' requires " + McpScopes.TOOLS_WRITE);
        }

        McpEnvelope<?> envelope = executeUntyped(connector, arguments != null ? arguments : Map.of(), caller, this.validator);
        long durationMs = System.currentTimeMillis() - start;
        this.events.publishEvent(ToolExecutionEvent.of(
                "invoke-connector", connectorId, caller.subject(), envelope.status().name(), durationMs
        ));
        return JsonSupport.toJson(envelope);
    }

    private static <REQ, RES> McpEnvelope<RES> executeUntyped(
            CapabilityConnector<REQ, RES> connector,
            Map<String, Object> rawArgs,
            CallerContext caller,
            Validator validator
    ) {
        REQ typedRequest;
        try {
            typedRequest = JsonSupport.mapper().convertValue(rawArgs, connector.requestType());
        } catch (IllegalArgumentException ex) {
            throw new ConnectorException(
                    ErrorCode.VALIDATION_FAILED,
                    connector.metadata().id(),
                    "Invalid arguments for connector " + connector.metadata().id(),
                    ex
            );
        }
        if (typedRequest != null) {
            Set<ConstraintViolation<REQ>> violations = validator.validate(typedRequest);
            if (!violations.isEmpty()) {
                String details = violations.stream()
                        .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                        .collect(Collectors.joining("; "));
                throw new ConnectorException(ErrorCode.VALIDATION_FAILED, connector.metadata().id(), details);
            }
        }
        return connector.executeAsync(typedRequest, caller).join();
    }
}
