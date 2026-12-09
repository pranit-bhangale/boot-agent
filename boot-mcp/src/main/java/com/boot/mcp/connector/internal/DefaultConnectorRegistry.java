package com.boot.mcp.connector.internal;

import com.boot.mcp.connector.api.CapabilityConnector;
import com.boot.mcp.connector.api.ConnectorMetadata;
import com.boot.mcp.connector.api.ConnectorRegistry;
import com.boot.mcp.connector.api.ResourceConnector;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Spring-backed registry auto-discovering all {@link CapabilityConnector} and {@link ResourceConnector} beans,
 * stored as an immutable {@link AtomicReference} snapshot for lock-free lookups.
 */
@Component
class DefaultConnectorRegistry implements ConnectorRegistry {

    private final AtomicReference<RegistrySnapshot> snapshot;

    DefaultConnectorRegistry(
            List<CapabilityConnector<?, ?>> capabilityList,
            List<ResourceConnector<?, ?>> resourceList
    ) {
        Map<String, CapabilityConnector<?, ?>> capabilities = capabilityList.stream()
                .collect(Collectors.toUnmodifiableMap(c -> c.metadata().id(), Function.identity()));
        Map<String, ResourceConnector<?, ?>> resources = resourceList.stream()
                .collect(Collectors.toUnmodifiableMap(ResourceConnector::id, Function.identity()));
        this.snapshot = new AtomicReference<>(new RegistrySnapshot(capabilities, resources));
    }

    @Override
    public Optional<CapabilityConnector<?, ?>> findCapability(String id) {
        return Optional.ofNullable(this.snapshot.get().capabilities().get(id));
    }

    @Override
    @SuppressWarnings("unchecked")
    public <REQ, RES> Optional<CapabilityConnector<REQ, RES>> findCapability(
            String id, Class<REQ> reqType, Class<RES> resType
    ) {
        CapabilityConnector<?, ?> found = this.snapshot.get().capabilities().get(id);
        if (found == null) return Optional.empty();
        if (!reqType.isAssignableFrom(found.requestType())
                || !resType.isAssignableFrom(found.responseType())) return Optional.empty();
        return Optional.of((CapabilityConnector<REQ, RES>) found);
    }

    @Override
    public Optional<ResourceConnector<?, ?>> findResource(String id) {
        return Optional.ofNullable(this.snapshot.get().resources().get(id));
    }

    @Override
    public List<ConnectorMetadata> listCapabilities() {
        return this.snapshot.get()
                .capabilities()
                .values()
                .stream()
                .map(CapabilityConnector::metadata)
                .toList();
    }

    private record RegistrySnapshot(
            Map<String, CapabilityConnector<?, ?>> capabilities,
            Map<String, ResourceConnector<?, ?>> resources
    ) {
    }
}
