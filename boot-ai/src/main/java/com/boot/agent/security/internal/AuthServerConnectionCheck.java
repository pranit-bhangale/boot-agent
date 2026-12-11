package com.boot.agent.security.internal;

import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@ConditionalOnProperty(name = "boot.auth-check.enabled", havingValue = "true", matchIfMissing = true)
class AuthServerConnectionCheck implements ApplicationRunner {

    private static final String REGISTRATION_ID = "boot-mcp";

    private final OAuth2AuthorizedClientManager manager;

    AuthServerConnectionCheck(OAuth2AuthorizedClientManager manager) {
        this.manager = manager;
    }

    @Override
    public void run(@NonNull ApplicationArguments args) {
        var request = OAuth2AuthorizeRequest.withClientRegistrationId(REGISTRATION_ID)
                .principal("boot-ai")
                .build();
        try {
            OAuth2AuthorizedClient client = manager.authorize(request);
            if (client == null) {
                throw new IllegalStateException("Auth server returned no authorized client");
            }
            log.info("[AUTH-CHECK] Token obtained for registration '{}' (scopes={}, expires={})",
                    REGISTRATION_ID, client.getAccessToken().getScopes(), client.getAccessToken().getExpiresAt());
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "Cannot obtain token for registration '" + REGISTRATION_ID
                            + "'. Check OAUTH2_TOKEN_URI, MCP_CLIENT_ID and MCP_CLIENT_SECRET, "
                            + "and that the auth server is running.", ex);
        }
    }
}
