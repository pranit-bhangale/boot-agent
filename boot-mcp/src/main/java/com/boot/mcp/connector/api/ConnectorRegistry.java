package com.boot.mcp.connector.api;

import java.util.List;
import java.util.Optional;

/**
 * Registry discovering all active {@link CapabilityConnector} and {@link ResourceConnector} beans.
 */
public interface ConnectorRegistry {

    Optional<CapabilityConnector<?, ?>> findCapability(String id);

    <REQ, RES> Optional<CapabilityConnector<REQ, RES>> findCapability(
            String id, Class<REQ> reqType, Class<RES> resType);

    Optional<ResourceConnector<?, ?>> findResource(String id);

    List<ConnectorMetadata> listCapabilities();
}
