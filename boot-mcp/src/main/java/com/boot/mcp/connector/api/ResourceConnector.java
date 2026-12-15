package com.boot.mcp.connector.api;

import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.shared.api.McpEnvelope;

import java.util.concurrent.CompletableFuture;

/**
 * Generic Service Provider Interface (SPI) for plugging any URI-addressable data source into {@code @McpResource}.
 *
 * @param <Q> query or URI parameter record
 * @param <R> resource payload type
 */
public interface ResourceConnector<Q, R> {

    ConnectorMetadata metadata();

    default String id() {
        return metadata().id();
    }

    Class<Q> queryType();

    Class<R> responseType();

    CompletableFuture<McpEnvelope<R>> fetchAsync(Q query, CallerContext caller);
}
