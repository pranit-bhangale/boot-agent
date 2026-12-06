package com.boot.authorization.client.internal;

import com.boot.authorization.client.api.ClientCatalogPort;
import com.boot.authorization.client.api.RegisteredClientDescriptor;
import com.boot.authorization.shared.api.AuthServerProperties;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Exposes non-secret registered client metadata to other Modulith modules.
 */
@Service
class ConfiguredClientCatalog implements ClientCatalogPort {

    private final Map<String, RegisteredClientDescriptor> descriptors;

    ConfiguredClientCatalog(AuthServerProperties properties) {
        this.descriptors = properties.clients()
                .entrySet()
                .stream()
                .collect(Collectors.toUnmodifiableMap(
                        Map.Entry::getKey, e ->
                                RegisteredClientDescriptor.builder()
                                        .clientId(e.getKey())
                                        .tenantId(e.getValue().tenantId())
                                        .scopes(e.getValue().scopes())
                                        .roles(e.getValue().roles())
                                        .build()
                ));
    }

    @Override
    public Optional<RegisteredClientDescriptor> findByClientId(String clientId) {
        return Optional.ofNullable(this.descriptors.get(clientId));
    }

    @Override
    public List<RegisteredClientDescriptor> listClients() {
        return List.copyOf(this.descriptors.values());
    }
}
