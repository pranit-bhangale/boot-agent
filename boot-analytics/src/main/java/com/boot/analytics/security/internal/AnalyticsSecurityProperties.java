package com.boot.analytics.security.internal;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Validated security properties for {@code boot-analytics}'s OAuth2 JWT Resource Server.
 */
@Validated
@ConfigurationProperties(prefix = "boot.analytics.security")
record AnalyticsSecurityProperties(
        @NotBlank @DefaultValue("boot-analytics") String expectedAudience,
        @NotBlank @DefaultValue("http://localhost:9000") String issuerUri,
        @NotBlank @DefaultValue("http://localhost:9000/oauth2/jwks") String jwkSetUri,
        String publicKeyPath
) {
    boolean hasPublicKeyPath() {
        return publicKeyPath != null && !publicKeyPath.isBlank();
    }
}
