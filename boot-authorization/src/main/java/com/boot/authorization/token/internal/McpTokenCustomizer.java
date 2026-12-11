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
 * Customizes issued access JWTs with audience, tenant, client ID, and roles claims,
 * and publishes a {@link TokenIssuedEvent} for asynchronous auditing.
 */
@Component
@RequiredArgsConstructor
class McpTokenCustomizer implements OAuth2TokenCustomizer<JwtEncodingContext> {

    private final ClientCatalogPort clientCatalog;
    private final ApplicationEventPublisher events;

    private static OAuth2AuthenticationException reject(String description) {
        return new OAuth2AuthenticationException(new OAuth2Error(OAuth2ErrorCodes.INVALID_CLIENT, description, null));
    }

    @Override
    public void customize(JwtEncodingContext context) {
        if (!OAuth2TokenType.ACCESS_TOKEN.equals(context.getTokenType())) return;
        String clientId = context.getRegisteredClient().getClientId();
        RegisteredClientDescriptor descriptor = this.clientCatalog.findByClientId(clientId)
                .orElseThrow(() -> reject("Client is not registered in the catalog"));
        List<String> audiences = descriptor.audiences();
        if (audiences == null || audiences.isEmpty()) {
            throw reject("Client has no audience configured");
        }
        if (descriptor.tenantId() == null || descriptor.tenantId().isBlank()) {
            throw reject("Client has no tenant configured");
        }
        if (descriptor.roles() == null || descriptor.roles().isEmpty()) {
            throw reject("Client has no roles configured");
        }
        context.getClaims().audience(audiences);
        context.getClaims().claim("azp", clientId);
        context.getClaims().claim("client_id", clientId);
        context.getClaims().claim("tenant_id", descriptor.tenantId());
        context.getClaims().claim("roles", descriptor.roles());
        String grantType = Objects.requireNonNull(context.getAuthorizationGrantType(),
                "Authorization grant type must not be null").getValue();
        this.events.publishEvent(TokenIssuedEvent.of(
                clientId, grantType, String.join(",", audiences), context.getAuthorizedScopes())
        );
    }
}
