package com.boot.authorization.token.internal;

import com.boot.authorization.client.api.RegisteredClientDescriptor;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Populates canonical audience, client identity, tenant, and role claims on access JWTs.
 */
@Component
class StandardClientClaimsCustomizer implements TokenClaimCustomizer {

    private static OAuth2AuthenticationException reject(String description) {
        return new OAuth2AuthenticationException(new OAuth2Error(OAuth2ErrorCodes.INVALID_CLIENT, description, null));
    }

    @Override
    public void customize(JwtEncodingContext context, RegisteredClientDescriptor descriptor) {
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
        String clientId = descriptor.clientId();
        context.getClaims().audience(audiences);
        context.getClaims().claim("azp", clientId);
        context.getClaims().claim("client_id", clientId);
        context.getClaims().claim("tenant_id", descriptor.tenantId());
        context.getClaims().claim("roles", descriptor.roles());
    }
}
