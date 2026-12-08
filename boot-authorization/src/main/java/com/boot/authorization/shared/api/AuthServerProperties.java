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
 * Strongly-typed, validated configuration for the OAuth2 Authorization Server.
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
        clients = clients != null ? Map.copyOf(clients) : Map.of();
    }

    public record JwkSpec(
            @DefaultValue("boot-auth-rsa-1") String keyId,
            @DefaultValue("") String publicKeyPath,
            @DefaultValue("") String privateKeyPath,
            @DefaultValue("") String publicKeyPem,
            @DefaultValue("") String privateKeyPem,
            @DefaultValue("true") boolean allowEphemeral
    ) {

        private static boolean hasText(String value) {
            return value != null && !value.isBlank();
        }

        public boolean hasPemPaths() {
            return hasText(publicKeyPath) && hasText(privateKeyPath);
        }

        public boolean hasInlinePem() {
            return hasText(publicKeyPem) && hasText(privateKeyPem);
        }
    }

    public record ClientSpec(
            @NotBlank String clientSecret,
            @DefaultValue("default") String tenantId,
            List<String> audiences,
            List<String> scopes,
            List<String> roles
    ) {
        public ClientSpec {
            audiences = audiences != null ? List.copyOf(audiences) : List.of();
            scopes = scopes != null ? List.copyOf(scopes) : List.of();
            roles = roles != null ? List.copyOf(roles) : List.of();
        }
    }
}