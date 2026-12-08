package com.boot.authorization.token.internal;

import com.boot.authorization.client.api.ClientCatalogPort;
import com.boot.authorization.shared.api.AuthServerProperties;
import com.boot.authorization.token.api.TokenIssuedEvent;
import org.springframework.context.ApplicationEventPublisher;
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
class McpJwtTokenCustomizer implements OAuth2TokenCustomizer<JwtEncodingContext> {

    private final AuthServerProperties properties;
    private final ClientCatalogPort clientCatalog;
    private final ApplicationEventPublisher events;

    McpJwtTokenCustomizer(
            AuthServerProperties properties,
            ClientCatalogPort clientCatalog,
            ApplicationEventPublisher events
    ) {
        this.properties = properties;
        this.clientCatalog = clientCatalog;
        this.events = events;
    }

    @Override
    public void customize(JwtEncodingContext context) {
        if (!OAuth2TokenType.ACCESS_TOKEN.equals(context.getTokenType())) return;
        String clientId = context.getRegisteredClient().getClientId();
        var descriptorOpt = this.clientCatalog.findByClientId(clientId);
        List<String> audiences = descriptorOpt
                .map(d -> d.audiences().isEmpty() ? List.of(this.properties.audience()) : d.audiences())
                .orElseGet(() -> List.of(this.properties.audience()));
        context.getClaims().audience(audiences);
        context.getClaims().claim("azp", clientId);
        context.getClaims().claim("client_id", clientId);
        descriptorOpt.ifPresent(descriptor -> {
            context.getClaims().claim("tenant_id", descriptor.tenantId());
            if (!descriptor.roles().isEmpty()) context.getClaims().claim("roles", descriptor.roles());
        });
        String grantType = Objects.requireNonNull(context.getAuthorizationGrantType(),
                "Authorization grant type must not be null").getValue();
        this.events.publishEvent(TokenIssuedEvent.of(
                clientId, grantType, String.join(",", audiences), context.getAuthorizedScopes()
        ));
    }
}
