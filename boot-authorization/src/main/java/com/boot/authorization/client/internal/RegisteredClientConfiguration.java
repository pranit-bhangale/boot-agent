package com.boot.authorization.client.internal;

import com.boot.authorization.shared.api.AuthServerProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.authorization.client.InMemoryRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;

import java.util.List;

/**
 * Registers configured OAuth2 clients into {@link RegisteredClientRepository}.
 */
@Configuration
@EnableConfigurationProperties(AuthServerProperties.class)
class RegisteredClientConfiguration {

    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    RegisteredClientRepository registeredClientRepository(
            AuthServerProperties properties,
            PasswordEncoder passwordEncoder,
            RegisteredClientMapper mapper
    ) {
        if (properties.clients().isEmpty()) {
            throw new IllegalStateException("At least one OAuth2 client must be configured under boot.auth.clients");
        }
        TokenSettings tokenSettings = TokenSettings.builder()
                .accessTokenTimeToLive(properties.accessTokenTtl())
                .refreshTokenTimeToLive(properties.refreshTokenTtl())
                .reuseRefreshTokens(false)
                .build();
        ClientSettings clientSettings = ClientSettings.builder()
                .requireAuthorizationConsent(false)
                .build();
        List<RegisteredClient> registered = properties.clients()
                .entrySet()
                .stream()
                .map(entry ->
                        mapper.map(entry.getKey(), entry.getValue(), tokenSettings, clientSettings, passwordEncoder))
                .toList();
        return new InMemoryRegisteredClientRepository(registered);
    }
}
