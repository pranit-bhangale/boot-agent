package com.boot.mcp.connector.api;

import java.util.List;
import java.util.Optional;

/**
 * Registry discovering all active {@link CapabilityConnector}, {@link ResourceConnector}, and {@link PromptConnector} beans.
 */
public interface ConnectorRegistry {

    Optional<CapabilityConnector<?, ?>> findCapability(String id);

    <REQ, RES> Optional<CapabilityConnector<REQ, RES>> findCapability(String id, Class<REQ> reqType, Class<RES> resType);

    <Q, R> Optional<ResourceConnector<Q, R>> findResource(String id, Class<Q> queryType, Class<R> responseType);

    <ARGS> Optional<PromptConnector<ARGS>> findPrompt(String id, Class<ARGS> argType);

    List<ConnectorMetadata> listCapabilities();

    List<ConnectorMetadata> listCapabilities(String categoryFilter);

    List<ConnectorMetadata> listResources();

    List<ConnectorMetadata> listPrompts();
}
