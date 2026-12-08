package com.boot.mcp.resource.internal;

import com.boot.mcp.connector.api.ConnectorMetadata;
import com.boot.mcp.connector.api.ConnectorRegistry;
import com.boot.mcp.connector.api.ResourceConnector;
import com.boot.mcp.resource.api.ResourceAccessEvent;
import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.security.api.CallerContextResolver;
import com.boot.mcp.shared.api.ExecutionMeta;
import com.boot.mcp.shared.api.JsonSupport;
import com.boot.mcp.shared.api.McpEnvelope;
import com.boot.mcp.shared.api.McpScopes;
import io.modelcontextprotocol.spec.McpSchema.ReadResourceResult;
import io.modelcontextprotocol.spec.McpSchema.TextResourceContents;
import org.springframework.ai.mcp.annotation.McpResource;
import org.springframework.ai.mcp.annotation.context.McpSyncRequestContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Exposes static and URI-templated MCP resources backed by {@link ResourceConnector}s and {@link ConnectorRegistry}.
 */
@Component
class ConnectorResources {

    private static final Pattern SAFE_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]{1,64}$");

    private final ConnectorRegistry registry;
    private final CallerContextResolver callerResolver;
    private final ApplicationEventPublisher events;

    ConnectorResources(
            ConnectorRegistry registry,
            CallerContextResolver callerResolver,
            ApplicationEventPublisher events
    ) {
        this.registry = registry;
        this.callerResolver = callerResolver;
        this.events = events;
    }

    @PreAuthorize("hasAuthority('" + McpScopes.RESOURCES_READ + "')")
    @McpResource(
            uri = "boot://catalog/connectors",
            name = "connector-catalog",
            title = "Registered Connector Catalog",
            mimeType = "application/json",
            description = "Returns metadata for all registered capability connectors and their required OAuth2 scopes."
    )
    ReadResourceResult getConnectorCatalog(McpSyncRequestContext context) {
        long start = System.currentTimeMillis();
        CallerContext caller = this.callerResolver.resolveCurrent();
        if (context != null) context.debug("Reading connector catalog for caller=" + caller.subject());
        
        @SuppressWarnings("unchecked")
        ResourceConnector<String, List<ConnectorMetadata>> connector =
                (ResourceConnector<String, List<ConnectorMetadata>>) this.registry
                        .findResource("connector-catalog")
                        .orElseThrow(() -> new IllegalStateException("Resource connector 'connector-catalog' missing"));

        McpEnvelope<List<ConnectorMetadata>> envelope = connector.fetchAsync(null, caller).join();
        long durationMs = System.currentTimeMillis() - start;
        this.events.publishEvent(ResourceAccessEvent.of(
                "boot://catalog/connectors", caller.subject(), envelope.status().name(), durationMs
        ));
        return jsonResourceResult("boot://catalog/connectors", envelope);
    }

    @PreAuthorize("hasAuthority('" + McpScopes.RESOURCES_READ + "')")
    @McpResource(
            uri = "boot://connector/{connectorId}/metadata",
            name = "connector-metadata",
            title = "Connector Metadata By ID",
            mimeType = "application/json",
            description = "Returns detailed metadata, risk level, timeout, and scope requirements for a specific connectorId."
    )
    ReadResourceResult getConnectorMetadata(String connectorId) {
        long start = System.currentTimeMillis();
        CallerContext caller = this.callerResolver.resolveCurrent();
        if (connectorId == null || !SAFE_ID_PATTERN.matcher(connectorId).matches()) {
            this.events.publishEvent(ResourceAccessEvent.of(
                    "boot://connector/invalid/metadata", caller.subject(), "VALIDATION_FAILED", 0L
            ));
            throw new IllegalArgumentException("Invalid connectorId format.");
        }

        String uri = "boot://connector/" + connectorId + "/metadata";
        ConnectorMetadata metadata = this.registry.findCapability(connectorId)
                .map(c -> c.metadata())
                .orElseThrow(() -> new IllegalArgumentException("Connector not found: " + connectorId));

        McpEnvelope<ConnectorMetadata> envelope = McpEnvelope.success(
                "connector-metadata", 1, metadata, ExecutionMeta.of("", connectorId, 0L, false)
        );
        long durationMs = System.currentTimeMillis() - start;
        this.events.publishEvent(ResourceAccessEvent.of(uri, caller.subject(), "SUCCESS", durationMs));
        return jsonResourceResult(uri, envelope);
    }

    private static ReadResourceResult jsonResourceResult(String uri, McpEnvelope<?> envelope) {
        TextResourceContents contents = TextResourceContents.builder(uri, JsonSupport.toJson(envelope))
                .mimeType("application/json")
                .build();
        return ReadResourceResult.builder(List.of(contents)).build();
    }
}
