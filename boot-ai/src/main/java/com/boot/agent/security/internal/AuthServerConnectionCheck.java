package com.boot.agent.security.internal;

import com.boot.agent.security.api.ClientSecurityProperties;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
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

    private final OAuth2AuthorizedClientManager manager;
    private final ClientSecurityProperties properties;

    AuthServerConnectionCheck(OAuth2AuthorizedClientManager manager, ClientSecurityProperties properties) {
        this.manager = manager;
        this.properties = properties;
    }

    @Override
    public void run(@NonNull ApplicationArguments args) {
        String registrationId = this.properties.mcpRegistrationId();
        var request = OAuth2AuthorizeRequest.withClientRegistrationId(registrationId)
                .principal("boot-ai")
                .build();
        try {
            OAuth2AuthorizedClient client = manager.authorize(request);
            if (client == null) {
                throw new IllegalStateException("Auth server returned no authorized client");
            }
            log.info("[AUTH-CHECK] Token obtained for registration '{}' (scopes={}, expires={})",
                    registrationId, client.getAccessToken().getScopes(), client.getAccessToken().getExpiresAt());
        } catch (Exception ex) {
            throw new IllegalStateException("""
                    Cannot obtain token for registration '%s'. \
                    Check OAUTH2_TOKEN_URI, MCP_CLIENT_ID and MCP_CLIENT_SECRET, \
                    and that the auth server is running.\
                    """.formatted(registrationId), ex);
        }
    }
}
