package com.boot.analytics.security.internal;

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
 * Validated security properties for {@code boot-analytics}'s OAuth2 JWT Resource Server.
 */
@Builder
@Validated
@ConfigurationProperties(prefix = "boot.analytics.security", ignoreUnknownFields = false)
record AnalyticsSecurityProperties(
        @NotBlank @DefaultValue("boot-analytics") String expectedAudience,
        @NotBlank @DefaultValue("http://localhost:9000") String issuerUri,
        @DefaultValue("http://localhost:9000/oauth2/jwks") String jwkSetUri,
        String publicKeyPath,
        @NotEmpty @DefaultValue("analytics-admin") List<@NotBlank String> allowedClientIds,
        @NotNull @DefaultValue("5s") Duration jwksConnectTimeout,
        @NotNull @DefaultValue("5s") Duration jwksReadTimeout,
        @NotNull @DefaultValue("30s") Duration clockSkew
) {
    AnalyticsSecurityProperties {
        allowedClientIds = allowedClientIds != null ? List.copyOf(allowedClientIds) : List.of();
    }

    private static boolean hasText(String v) {
        return v != null && !v.isBlank();
    }

    boolean hasPublicKeyPath() {
        return hasText(publicKeyPath);
    }

    boolean hasJwkSetUri() {
        return hasText(jwkSetUri);
    }
}
