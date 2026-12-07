package com.boot.authorization.client.api;

import java.util.List;
import java.util.Optional;

/**
 * Port exposing registered client metadata (excluding secrets) for JWT customization and auditing.
 */
public interface ClientCatalogPort {

    Optional<RegisteredClientDescriptor> findByClientId(String clientId);

    List<RegisteredClientDescriptor> listClients();
}
