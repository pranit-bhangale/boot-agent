package com.boot.authorization.token.internal;

import com.boot.authorization.client.api.ClientCatalogPort;
import com.boot.authorization.client.api.RegisteredClientDescriptor;
import com.boot.authorization.token.api.TokenIssuedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

/**
 * Composite {@link OAuth2TokenCustomizer} delegating claim enrichment to {@link TokenClaimCustomizer}
 * strategies and publishing a {@link TokenIssuedEvent} for asynchronous auditing.
 */
@Component
@RequiredArgsConstructor
class McpTokenCustomizer implements OAuth2TokenCustomizer<JwtEncodingContext> {

    private final ClientCatalogPort clientCatalog;
    private final List<TokenClaimCustomizer> claimCustomizers;
    private final ApplicationEventPublisher events;

    @Override
    public void customize(JwtEncodingContext context) {
        if (!OAuth2TokenType.ACCESS_TOKEN.equals(context.getTokenType())) {
            return;
        }
        String clientId = context.getRegisteredClient().getClientId();
        RegisteredClientDescriptor descriptor = this.clientCatalog.findByClientId(clientId)
                .orElseThrow(() -> new OAuth2AuthenticationException(
                        new OAuth2Error(OAuth2ErrorCodes.INVALID_CLIENT, "Client is not registered in the catalog", null)));
        this.claimCustomizers.forEach(customizer -> customizer.customize(context, descriptor));
        String grantType = Objects.requireNonNull(context.getAuthorizationGrantType(),
                "Authorization grant type must not be null").getValue();
        this.events.publishEvent(TokenIssuedEvent.of(
                clientId, grantType, String.join(",", descriptor.audiences()), context.getAuthorizedScopes())
        );
    }
}
