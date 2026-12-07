package com.boot.authorization.client.api;

import lombok.Builder;

import java.util.List;

/**
 * Non-secret metadata for a registered OAuth2 client.
 */
@Builder(toBuilder = true)
public record RegisteredClientDescriptor(
        String clientId,
        String tenantId,
        List<String> scopes,
        List<String> roles
) {
    public RegisteredClientDescriptor {
        scopes = scopes != null ? List.copyOf(scopes) : List.of();
        roles = roles != null ? List.copyOf(roles) : List.of();
    }
}
