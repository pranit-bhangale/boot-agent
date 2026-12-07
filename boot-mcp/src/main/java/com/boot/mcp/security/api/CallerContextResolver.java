package com.boot.mcp.security.api;

/**
 * Resolves the active {@link CallerContext} from Spring Security context (including across virtual threads
 * when propagated via {@code DelegatingSecurityContextExecutorService}).
 */
public interface CallerContextResolver {

    CallerContext resolveCurrent();
}
