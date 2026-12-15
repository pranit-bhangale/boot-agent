package com.boot.mcp.connector.api;

import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.security.api.CallerContextResolver;
import com.boot.mcp.shared.api.JsonSupport;
import com.boot.mcp.shared.api.McpEnvelope;
import jakarta.validation.Validator;

import java.util.concurrent.CompletableFuture;

/**
 * Template Method base class for concrete {@code @McpTool} connectors implementing {@link CapabilityConnector}.
 * Subclasses live inside the {@code tool} module alongside their {@code @McpTool} method and only focus on domain logic.
 *
 * @param <REQ> strongly-typed request input
 * @param <RES> strongly-typed response payload
 */
public abstract class AbstractToolConnector<REQ, RES>
        extends AbstractConnectorSupport implements CapabilityConnector<REQ, RES> {

    private final ResilientConnectorRunner runner;

    protected AbstractToolConnector(
            ResilientConnectorRunner runner,
            CallerContextResolver callerResolver,
            Validator validator
    ) {
        super(callerResolver, validator);
        this.runner = runner;
    }

    protected final String invokeTool(String toolName, REQ request) {
        long start = System.currentTimeMillis();
        CallerContext caller = resolveCaller();
        McpEnvelope<RES> envelope = executeAsync(request, caller).join();
        long durationMs = System.currentTimeMillis() - start;
        afterToolExecution(toolName, metadata().id(), caller, envelope, durationMs);
        return JsonSupport.toJson(envelope);
    }

    @Override
    public CompletableFuture<McpEnvelope<RES>> executeAsync(REQ request, CallerContext caller) {
        validateInput(metadata().id(), request);
        CallerContext effectiveCaller = caller != null ? caller : CallerContext.ANONYMOUS;
        return this.runner.run(
                metadata(),
                request,
                effectiveCaller,
                this::cacheKey,
                () -> doExecute(request, effectiveCaller)
        );
    }

    protected void afterToolExecution(
            String toolName,
            String connectorId,
            CallerContext caller,
            McpEnvelope<RES> envelope,
            long durationMs
    ) {
    }

    protected String cacheKey(REQ request) {
        return null;
    }

    protected abstract RES doExecute(REQ request, CallerContext caller);
}
