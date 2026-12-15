package com.boot.mcp.connector.internal;

import com.boot.mcp.connector.api.CapabilityConnector;
import com.boot.mcp.connector.api.ConnectorMetadata;
import com.boot.mcp.connector.api.ConnectorRegistry;
import com.boot.mcp.connector.api.PromptConnector;
import com.boot.mcp.connector.api.ResourceConnector;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Spring-backed registry auto-discovering all tool, resource, and prompt connector beans.
 */
@Component
class DefaultConnectorRegistry implements ConnectorRegistry {

    private final Map<String, CapabilityConnector<?, ?>> capabilities;
    private final Map<String, ResourceConnector<?, ?>> resources;
    private final Map<String, PromptConnector<?>> prompts;

    DefaultConnectorRegistry(
            ObjectProvider<List<CapabilityConnector<?, ?>>> capabilityListProvider,
            ObjectProvider<List<ResourceConnector<?, ?>>> resourceListProvider,
            ObjectProvider<List<PromptConnector<?>>> promptListProvider
    ) {
        this.capabilities = capabilityListProvider.getIfAvailable(List::of).stream()
                .collect(Collectors.toUnmodifiableMap(c -> c.metadata().id(), Function.identity()));
        this.resources = resourceListProvider.getIfAvailable(List::of).stream()
                .collect(Collectors.toUnmodifiableMap(ResourceConnector::id, Function.identity()));
        this.prompts = promptListProvider.getIfAvailable(List::of).stream()
                .collect(Collectors.toUnmodifiableMap(PromptConnector::id, Function.identity()));
    }

    @Override
    public Optional<CapabilityConnector<?, ?>> findCapability(String id) {
        return Optional.ofNullable(this.capabilities.get(id));
    }

    @Override
    @SuppressWarnings("unchecked")
    public <REQ, RES> Optional<CapabilityConnector<REQ, RES>> findCapability(
            String id, Class<REQ> reqType, Class<RES> resType
    ) {
        CapabilityConnector<?, ?> found = this.capabilities.get(id);
        if (found == null) {
            return Optional.empty();
        }
        if (!found.requestType().equals(reqType) || !resType.isAssignableFrom(found.responseType())) {
            return Optional.empty();
        }
        return Optional.of((CapabilityConnector<REQ, RES>) found);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <Q, R> Optional<ResourceConnector<Q, R>> findResource(
            String id, Class<Q> queryType, Class<R> responseType
    ) {
        ResourceConnector<?, ?> found = this.resources.get(id);
        if (found == null) {
            return Optional.empty();
        }
        if (!found.queryType().equals(queryType) || !responseType.isAssignableFrom(found.responseType())) {
            return Optional.empty();
        }
        return Optional.of((ResourceConnector<Q, R>) found);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <ARGS> Optional<PromptConnector<ARGS>> findPrompt(String id, Class<ARGS> argType) {
        PromptConnector<?> found = this.prompts.get(id);
        if (found == null || !found.argumentType().equals(argType)) {
            return Optional.empty();
        }
        return Optional.of((PromptConnector<ARGS>) found);
    }

    @Override
    public List<ConnectorMetadata> listCapabilities() {
        return listCapabilities(null);
    }

    @Override
    public List<ConnectorMetadata> listCapabilities(String categoryFilter) {
        String normalized = (categoryFilter == null || categoryFilter.isBlank()) ? null : categoryFilter.trim();
        return this.capabilities.values()
                .stream()
                .map(CapabilityConnector::metadata)
                .filter(meta -> normalized == null || meta.category().equalsIgnoreCase(normalized))
                .toList();
    }

    @Override
    public List<ConnectorMetadata> listResources() {
        return this.resources.values().stream().map(ResourceConnector::metadata).toList();
    }

    @Override
    public List<ConnectorMetadata> listPrompts() {
        return this.prompts.values().stream().map(PromptConnector::metadata).toList();
    }
}
