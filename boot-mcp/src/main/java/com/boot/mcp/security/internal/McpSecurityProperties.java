package com.boot.mcp.security.internal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.List;

/**
 * Validated security properties for {@code boot-mcp}'s OAuth2 JWT Resource Server.
 */
@Builder
@Validated
@ConfigurationProperties(prefix = "boot.mcp.security", ignoreUnknownFields = false)
public record McpSecurityProperties(
        @NotBlank @DefaultValue("boot-mcp") String expectedAudience,
        @NotBlank @DefaultValue("http://localhost:9000") String issuerUri,
        String jwkSetUri,
        String publicKeyPath,
        @NotEmpty List<@NotBlank String> allowedClientIds,
        @NotNull @DefaultValue("5s") Duration jwksConnectTimeout,
        @NotNull @DefaultValue("5s") Duration jwksReadTimeout,
        @NotNull @DefaultValue("30s") Duration clockSkew
) {
    public McpSecurityProperties {
        allowedClientIds = allowedClientIds != null ? List.copyOf(allowedClientIds) : List.of();
    }

    private static boolean hasText(String v) {
        return v != null && !v.isBlank();
    }

    public boolean hasPublicKeyPath() {
        return hasText(publicKeyPath);
    }

    public boolean hasJwkSetUri() {
        return hasText(jwkSetUri);
    }
}