package com.boot.authorization.token.api;

import lombok.Builder;

import java.time.Instant;
import java.util.Set;

/**
 * Domain event published whenever an access JWT is minted (never includes the raw token string).
 */
@Builder
public record TokenIssuedEvent(
        String clientId,
        String grantType,
        String audience,
        Set<String> scopes,
        Instant timestamp
) {
    public TokenIssuedEvent {
        scopes = scopes != null ? Set.copyOf(scopes) : Set.of();
        if (timestamp == null) timestamp = Instant.now();
    }

    public static TokenIssuedEvent of(String clientId, String grantType, String audience, Set<String> scopes) {
        return TokenIssuedEvent.builder()
                .clientId(clientId)
                .grantType(grantType)
                .audience(audience)
                .scopes(scopes)
                .timestamp(Instant.now())
                .build();
    }
}
