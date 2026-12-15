package com.boot.agent.security.api;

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
 * Validated security configuration for {@code boot-ai}'s outbound OAuth2 MCP client bridge
 * and inbound JWT-protected operator admin API ({@code aud=boot-ai-admin}).
 */
@Builder
@Validated
@ConfigurationProperties(prefix = "boot.agent.security")
public record ClientSecurityProperties(
        @NotBlank @DefaultValue("boot-mcp") String mcpRegistrationId,
        @DefaultValue("true") boolean requireMcpAuthToken,
        @NotBlank @DefaultValue("boot-ai-admin") String expectedAudience,
        @NotBlank @DefaultValue("http://localhost:9000") String issuerUri,
        @DefaultValue("http://localhost:9000/oauth2/jwks") String jwkSetUri,
        @NotEmpty @DefaultValue("boot-ai-admin") List<@NotBlank String> allowedClientIds,
        @NotNull @DefaultValue("5s") Duration jwksConnectTimeout,
        @NotNull @DefaultValue("5s") Duration jwksReadTimeout,
        @NotNull @DefaultValue("30s") Duration clockSkew
) {
    public ClientSecurityProperties {
        allowedClientIds = allowedClientIds != null ? List.copyOf(allowedClientIds) : List.of();
    }
}
