package com.boot.authorization.client.internal;

import com.boot.authorization.shared.api.AuthServerProperties.ClientSpec;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Single-responsibility mapper converting {@link ClientSpec} configuration into Spring Security {@link RegisteredClient}.
 */
@Component
class RegisteredClientMapper {

    RegisteredClient map(
            String clientId, ClientSpec spec,
            TokenSettings tokenSettings,
            ClientSettings clientSettings,
            PasswordEncoder passwordEncoder
    ) {
        RegisteredClient.Builder builder = RegisteredClient
                .withId(UUID.nameUUIDFromBytes(clientId.getBytes(StandardCharsets.UTF_8)).toString())
                .clientId(clientId)
                .clientSecret(passwordEncoder.encode(spec.clientSecret()))
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
                .tokenSettings(tokenSettings)
                .clientSettings(clientSettings);
        spec.scopes().forEach(builder::scope);
        return builder.build();
    }
}
