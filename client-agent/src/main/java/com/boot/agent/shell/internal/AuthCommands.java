package com.boot.agent.shell.internal;

import com.boot.agent.security.api.ClientSecurityProperties;
import com.boot.agent.security.api.TokenProvider;
import org.springframework.shell.core.command.annotation.Command;
import org.springframework.stereotype.Component;

/**
 * Spring Shell 4.0 command showing OAuth2 client authentication status (never prints raw tokens).
 */
@Component
class AuthCommands {

    private final TokenProvider tokenProvider;
    private final ClientSecurityProperties securityProperties;

    AuthCommands(TokenProvider tokenProvider, ClientSecurityProperties securityProperties) {
        this.tokenProvider = tokenProvider;
        this.securityProperties = securityProperties;
    }

    @Command(name = "auth-status", group = "Security", description = "Check OAuth2 Bearer token status for boot-mcp")
    String authStatus() {
        TokenProvider.TokenStatus status = this.tokenProvider.getTokenStatus(
                this.securityProperties.mcpRegistrationId());
        return """
                Registration : %s
                Active       : %s
                Principal    : %s
                Scopes       : %s
                Expires At   : %s
                Detail       : %s
                """.formatted(
                status.registrationId(),
                status.active(),
                status.principalName(),
                status.scopes(),
                status.expiresAt(),
                status.message()
        );
    }
}
