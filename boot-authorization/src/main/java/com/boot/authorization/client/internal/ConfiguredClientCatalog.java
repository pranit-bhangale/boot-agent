package com.boot.authorization.client.internal;

import com.boot.authorization.client.api.ClientCatalogPort;
import com.boot.authorization.client.api.RegisteredClientDescriptor;
import com.boot.authorization.shared.api.AuthServerProperties;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * Exposes non-secret registered client metadata to other Modulith modules via an {@link AtomicReference} snapshot.
 */
@Service
class ConfiguredClientCatalog implements ClientCatalogPort {

    private final AtomicReference<Map<String, RegisteredClientDescriptor>> descriptors;

    ConfiguredClientCatalog(AuthServerProperties properties) {
        Map<String, RegisteredClientDescriptor> initial = properties.clients()
                .entrySet()
                .stream()
                .collect(Collectors.toUnmodifiableMap(
                        Map.Entry::getKey, e ->
                                RegisteredClientDescriptor.builder()
                                        .clientId(e.getKey())
                                        .tenantId(e.getValue().tenantId())
                                        .audiences(e.getValue().audiences())
                                        .scopes(e.getValue().scopes())
                                        .roles(e.getValue().roles())
                                        .build()
                ));
        this.descriptors = new AtomicReference<>(initial);
    }

    @Override
    public Optional<RegisteredClientDescriptor> findByClientId(String clientId) {
        return Optional.ofNullable(this.descriptors.get().get(clientId));
    }

    @Override
    public List<RegisteredClientDescriptor> listClients() {
        return List.copyOf(this.descriptors.get().values());
    }
}
