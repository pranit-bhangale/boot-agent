package com.boot.agent.security.api;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Validated security configuration for {@code client-agent}'s OAuth2 MCP client bridge and local API.
 */
@Validated
@ConfigurationProperties(prefix = "boot.agent.security")
public record ClientSecurityProperties(
        @NotBlank @DefaultValue("boot-mcp") String mcpRegistrationId,
        @DefaultValue("true") boolean requireMcpAuthToken
) {
    public ClientSecurityProperties {
        if (mcpRegistrationId == null || mcpRegistrationId.isBlank()) {
            mcpRegistrationId = "boot-mcp";
        }
    }
}
