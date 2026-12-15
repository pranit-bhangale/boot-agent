package com.boot.analytics.security.internal;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AnalyticsJwtValidationTests {

    @Test
    void acceptsAnalyticsAdminClientAndRejectsOtherClients() {
        OAuth2TokenValidator<Jwt> validator = AnalyticsSecurityConfiguration.allowedClientValidator(List.of("analytics-admin"));

        Jwt adminToken = Jwt.withTokenValue("t1")
                .header("alg", "RS256")
                .subject("analytics-admin")
                .claim("azp", "analytics-admin")
                .claim("client_id", "analytics-admin")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
        assertThat(validator.validate(adminToken).hasErrors()).isFalse();

        Jwt mcpToken = Jwt.withTokenValue("t2")
                .header("alg", "RS256")
                .subject("boot-ai")
                .claim("azp", "boot-ai")
                .claim("client_id", "boot-ai")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
        assertThat(validator.validate(mcpToken).hasErrors()).isTrue();
    }
}
