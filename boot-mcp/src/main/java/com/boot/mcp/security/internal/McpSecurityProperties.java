package com.boot.mcp.security.internal;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Validated security properties for {@code boot-mcp}'s OAuth2 JWT Resource Server.
 */
@Validated
@ConfigurationProperties(prefix = "boot.mcp.security")
public record McpSecurityProperties(
        @NotBlank @DefaultValue("boot-mcp") String expectedAudience,
        @NotBlank @DefaultValue("http://localhost:9000") String issuerUri,
        @NotBlank @DefaultValue("http://localhost:9000/oauth2/jwks") String jwkSetUri,
        String publicKeyPath
) {
    public McpSecurityProperties {
        if (expectedAudience == null || expectedAudience.isBlank()) {
            expectedAudience = "boot-mcp";
        }
        if (issuerUri == null || issuerUri.isBlank()) {
            issuerUri = "http://localhost:9000";
        }
        if (jwkSetUri == null || jwkSetUri.isBlank()) {
            jwkSetUri = issuerUri.replaceAll("/+$", "") + "/oauth2/jwks";
        }
    }

    public boolean hasPublicKeyPath() {
        return publicKeyPath != null && !publicKeyPath.isBlank();
    }
}
