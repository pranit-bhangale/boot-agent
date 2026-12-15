package com.boot.mcp.connector.api;

import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.security.api.CallerContextResolver;
import com.boot.mcp.shared.api.JsonSupport;
import com.boot.mcp.shared.api.McpEnvelope;
import io.modelcontextprotocol.spec.McpSchema.ReadResourceResult;
import io.modelcontextprotocol.spec.McpSchema.TextResourceContents;
import jakarta.validation.Validator;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Template Method base class for concrete {@code @McpResource} connectors implementing {@link ResourceConnector}.
 * Subclasses live inside the {@code resource} module alongside their {@code @McpResource} endpoint.
 *
 * @param <Q> query or URI parameter record
 * @param <R> resource payload type
 */
public abstract class AbstractResourceConnector<Q, R>
        extends AbstractConnectorSupport implements ResourceConnector<Q, R> {

    private final ResilientConnectorRunner runner;

    protected AbstractResourceConnector(
            ResilientConnectorRunner runner,
            CallerContextResolver callerResolver,
            Validator validator
    ) {
        super(callerResolver, validator);
        this.runner = runner;
    }

    protected final ReadResourceResult readJsonResource(String uri, Q query) {
        long start = System.currentTimeMillis();
        CallerContext caller = resolveCaller();
        McpEnvelope<R> envelope = fetchAsync(query, caller).join();
        long durationMs = System.currentTimeMillis() - start;
        afterResourceRead(uri, caller, envelope, durationMs);
        TextResourceContents contents = TextResourceContents.builder(uri, JsonSupport.toJson(envelope))
                .mimeType("application/json")
                .build();
        return ReadResourceResult.builder(List.of(contents)).build();
    }

    @Override
    public CompletableFuture<McpEnvelope<R>> fetchAsync(Q query, CallerContext caller) {
        validateInput(metadata().id(), query);
        CallerContext effectiveCaller = caller != null ? caller : CallerContext.ANONYMOUS;
        return this.runner.run(
                metadata(),
                query,
                effectiveCaller,
                this::cacheKey,
                () -> doFetch(query, effectiveCaller)
        );
    }

    protected void afterResourceRead(
            String uri,
            CallerContext caller,
            McpEnvelope<R> envelope,
            long durationMs
    ) {
    }

    protected String cacheKey(Q query) {
        return null;
    }

    protected abstract R doFetch(Q query, CallerContext caller);
}
