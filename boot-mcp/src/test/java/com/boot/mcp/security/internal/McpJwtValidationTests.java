package com.boot.mcp.security.internal;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class McpJwtValidationTests {

    @Test
    void acceptsAllowedClientIdAndRejectsUnauthorizedClient() {
        OAuth2TokenValidator<Jwt> validator = McpServerSecurityConfiguration.allowedClientValidator(List.of("boot-ai"));

        Jwt valid = Jwt.withTokenValue("t1")
                .header("alg", "RS256")
                .subject("boot-ai")
                .claim("azp", "boot-ai")
                .claim("client_id", "boot-ai")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
        assertThat(validator.validate(valid).hasErrors()).isFalse();

        Jwt analyticsClient = Jwt.withTokenValue("t2")
                .header("alg", "RS256")
                .subject("analytics-admin")
                .claim("azp", "analytics-admin")
                .claim("client_id", "analytics-admin")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
        assertThat(validator.validate(analyticsClient).hasErrors()).isTrue();
    }
}
