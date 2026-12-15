package com.boot.mcp.connector.api;

import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.shared.api.McpEnvelope;

import java.util.concurrent.CompletableFuture;

/**
 * Generic Service Provider Interface (SPI) for plugging any external API, database,
 * filesystem, or internal domain capability into the MCP server.
 *
 * @param <REQ> strongly-typed request input
 * @param <RES> strongly-typed response payload
 */
public interface CapabilityConnector<REQ, RES> {

    ConnectorMetadata metadata();

    Class<REQ> requestType();

    Class<RES> responseType();

    CompletableFuture<McpEnvelope<RES>> executeAsync(REQ request, CallerContext caller);
}
