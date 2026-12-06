package com.boot.authorization.shared.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Strongly-typed, JSR-380 validated configuration for the OAuth2 Authorization Server.
 */
@Validated
@ConfigurationProperties(prefix = "boot.auth")
public record AuthServerProperties(
        @NotBlank @DefaultValue("http://localhost:9000") String issuerUri,
        @NotBlank @DefaultValue("boot-mcp") String audience,
        @DefaultValue("1h") Duration accessTokenTtl,
        @DefaultValue("24h") Duration refreshTokenTtl,
        @Valid JwkSpec jwk,
        Map<String, @Valid ClientSpec> clients
) {
    public AuthServerProperties {
        if (issuerUri == null || issuerUri.isBlank()) {
            issuerUri = "http://localhost:9000";
        }
        if (audience == null || audience.isBlank()) {
            audience = "boot-mcp";
        }
        if (accessTokenTtl == null || accessTokenTtl.isNegative() || accessTokenTtl.isZero()) {
            accessTokenTtl = Duration.ofHours(1);
        }
        if (refreshTokenTtl == null || refreshTokenTtl.isNegative() || refreshTokenTtl.isZero()) {
            refreshTokenTtl = Duration.ofHours(24);
        }
        if (jwk == null) {
            jwk = new JwkSpec("boot-auth-rsa-1", "", "", "", "");
        }
        clients = clients != null ? Map.copyOf(clients) : Map.of();
    }

    public record JwkSpec(
            @DefaultValue("boot-auth-rsa-1") String keyId,
            String publicKeyPath,
            String privateKeyPath,
            String publicKeyPem,
            String privateKeyPem
    ) {
        public JwkSpec {
            if (keyId == null || keyId.isBlank()) {
                keyId = "boot-auth-rsa-1";
            }
        }

        public boolean hasPemPaths() {
            return hasText(publicKeyPath) && hasText(privateKeyPath);
        }

        public boolean hasInlinePem() {
            return hasText(publicKeyPem) && hasText(privateKeyPem);
        }

        private static boolean hasText(String value) {
            return value != null && !value.isBlank();
        }
    }

    public record ClientSpec(
            @NotBlank String clientSecret,
            @DefaultValue("default") String tenantId,
            List<String> scopes,
            List<String> roles
    ) {
        public ClientSpec {
            if (tenantId == null || tenantId.isBlank()) {
                tenantId = "default";
            }
            scopes = scopes != null ? List.copyOf(scopes) : List.of();
            roles = roles != null ? List.copyOf(roles) : List.of();
        }
    }
}
