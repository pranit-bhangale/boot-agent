package com.boot.authorization.shared.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Strongly-typed, validated configuration for the OAuth2 Authorization Server.
 */
@Builder
@Validated
@ConfigurationProperties(prefix = "boot.auth", ignoreUnknownFields = false)
public record AuthServerProperties(
        @NotBlank @DefaultValue("http://localhost:9000") String issuerUri,
        @NotNull @DefaultValue("1h") Duration accessTokenTtl,
        @NotNull @Valid @DefaultValue JwkSpec jwk,
        @NotEmpty Map<@NotBlank String, @Valid ResourceServerSpec> resourceServers,
        @NotEmpty Map<@NotBlank String, @Valid ClientSpec> clients
) {

    public AuthServerProperties {
        resourceServers = resourceServers != null ? Map.copyOf(resourceServers) : Map.of();
        clients = clients != null ? Map.copyOf(clients) : Map.of();
    }

    @Builder
    public record JwkSpec(
            @NotBlank @DefaultValue("boot-auth-rsa-1") String keyId,
            @DefaultValue("key/public_key.pem") String publicKeyPath,
            @DefaultValue("key/private_key.pem") String privateKeyPath,
            String publicKeyPem,
            String privateKeyPem,
            @DefaultValue("false") boolean allowEphemeral
    ) {
        private static boolean hasText(String v) {
            return v != null && !v.isBlank();
        }

        public boolean hasPemPaths() {
            return hasText(publicKeyPath) && hasText(privateKeyPath);
        }

        public boolean hasInlinePem() {
            return hasText(publicKeyPem) && hasText(privateKeyPem);
        }

        public boolean isPartial() {
            return hasText(publicKeyPath) != hasText(privateKeyPath)
                    || hasText(publicKeyPem) != hasText(privateKeyPem);
        }
    }

    @Builder
    public record ResourceServerSpec(@NotBlank String scopePrefix) {
    }

    @Builder
    public record ClientSpec(
            @NotBlank String clientSecret,
            @NotBlank @DefaultValue("default") String tenantId,
            @NotEmpty List<@NotBlank String> audiences,
            @NotEmpty List<@NotBlank String> scopes,
            @NotEmpty List<@NotBlank String> roles
    ) {
        public ClientSpec {
            audiences = audiences != null ? List.copyOf(audiences) : List.of();
            scopes = scopes != null ? List.copyOf(scopes) : List.of();
            roles = roles != null ? List.copyOf(roles) : List.of();
        }
    }
}