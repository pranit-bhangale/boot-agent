package com.boot.mcp.connector.internal;

import com.boot.mcp.connector.api.CapabilityConnector;
import com.boot.mcp.connector.api.ConnectorMetadata;
import com.boot.mcp.connector.api.ResourceConnector;
import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.shared.api.ExecutionMeta;
import com.boot.mcp.shared.api.McpEnvelope;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Reference {@link ResourceConnector} exposing metadata of all registered connectors.
 */
@Service
class ConnectorCatalogResourceConnector implements ResourceConnector<String, List<ConnectorMetadata>> {

    private final List<CapabilityConnector<?, ?>> capabilityConnectors;

    ConnectorCatalogResourceConnector(List<CapabilityConnector<?, ?>> capabilityConnectors) {
        this.capabilityConnectors = capabilityConnectors != null ? capabilityConnectors : List.of();
    }

    @Override
    public String id() {
        return "connector-catalog";
    }

    @Override
    public Class<String> queryType() {
        return String.class;
    }

    @Override
    @SuppressWarnings("unchecked")
    public Class<List<ConnectorMetadata>> responseType() {
        return (Class<List<ConnectorMetadata>>) (Class<?>) List.class;
    }

    @Override
    public CompletableFuture<McpEnvelope<List<ConnectorMetadata>>> fetchAsync(String filterCategory, CallerContext caller) {
        String normalized = (filterCategory == null || filterCategory.isBlank()) ? null : filterCategory.trim();
        List<ConnectorMetadata> all = this.capabilityConnectors.stream()
                .map(CapabilityConnector::metadata)
                .filter(meta -> normalized == null || meta.category().equalsIgnoreCase(normalized))
                .toList();
        ExecutionMeta execMeta = ExecutionMeta.of("", id(), 0L, false);
        return CompletableFuture.completedFuture(McpEnvelope.success(id(), all.size(), all, execMeta));
    }
}
