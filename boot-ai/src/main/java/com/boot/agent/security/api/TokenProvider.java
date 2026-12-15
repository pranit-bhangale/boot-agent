package com.boot.agent.security.api;

import lombok.Builder;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;

/**
 * Provides OAuth2 access tokens and non-secret token metadata for outbound MCP calls.
 */
public interface TokenProvider {

    Optional<String> resolveBearerToken(String registrationId);

    TokenStatus getTokenStatus(String registrationId);

    @Builder(toBuilder = true)
    record TokenStatus(
            String registrationId,
            boolean active,
            String principalName,
            Set<String> scopes,
            Instant expiresAt,
            String message
    ) {
        public TokenStatus {
            scopes = scopes != null ? Set.copyOf(scopes) : Set.of();
        }
    }
}
