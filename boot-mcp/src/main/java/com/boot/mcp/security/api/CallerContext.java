package com.boot.mcp.security.api;

import lombok.Builder;

import java.util.Set;

/**
 * Immutable security context representing the authenticated MCP caller.
 */
@Builder(toBuilder = true)
public record CallerContext(
        String subject,
        String clientId,
        String tenantId,
        Set<String> scopes,
        Set<String> roles,
        boolean authenticated
) {
    public static final CallerContext ANONYMOUS = CallerContext.builder()
            .subject("anonymous")
            .clientId("none")
            .tenantId("default")
            .authenticated(false)
            .build();

    public CallerContext {
        subject = subject != null ? subject : "anonymous";
        clientId = clientId != null ? clientId : "unknown";
        tenantId = (tenantId != null && !tenantId.isBlank()) ? tenantId : "default";
        scopes = scopes != null ? Set.copyOf(scopes) : Set.of();
        roles = roles != null ? Set.copyOf(roles) : Set.of();
    }

    public boolean hasScope(String scope) {
        return scopes.contains(scope);
    }
}
