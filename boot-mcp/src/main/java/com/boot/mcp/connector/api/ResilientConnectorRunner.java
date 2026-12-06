package com.boot.mcp.connector.api;

import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.shared.api.McpEnvelope;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Reusable generic runner applying rate-limiting, optional caching, virtual-thread async execution,
 * timeout enforcement, and standardized {@link McpEnvelope} error handling for any connector.
 */
public interface ResilientConnectorRunner {

    <REQ, RES> CompletableFuture<McpEnvelope<RES>> run(
            ConnectorMetadata metadata,
            REQ request,
            CallerContext caller,
            Function<REQ, String> cacheKeyBuilder,
            Supplier<RES> action
    );
}
