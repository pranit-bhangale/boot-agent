package com.boot.authorization.client.internal;

import com.boot.authorization.shared.api.AuthServerProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.client.JdbcRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;

import java.util.List;

/**
 * Registers validated OAuth2 clients, authorizations, and consents in PostgreSQL-backed
 * Spring Authorization Server JDBC repositories after Flyway schema initialization.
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
            JdbcOperations jdbcOperations,
            AuthServerProperties properties,
            PasswordEncoder passwordEncoder,
            RegisteredClientMapper mapper,
            ConfiguredClientCatalog clientCatalog,
            List<ClientPolicyValidator> validators
    ) {
        if (properties.clients().isEmpty()) {
            throw new IllegalStateException("At least one OAuth2 client must be configured under boot.auth.clients");
        }
        properties.resourceServers().forEach((id, spec) -> clientCatalog.upsertResourceServer(id, spec.scopePrefix()));
        properties.clients().forEach((clientId, spec) ->
                validators.forEach(validator -> validator.validate(clientId, spec, properties)));

        TokenSettings tokenSettings = TokenSettings.builder()
                .accessTokenTimeToLive(properties.accessTokenTtl())
                .build();
        ClientSettings clientSettings = ClientSettings.builder()
                .requireAuthorizationConsent(false)
                .build();

        JdbcRegisteredClientRepository repository = new JdbcRegisteredClientRepository(jdbcOperations);
        properties.clients().forEach((clientId, spec) -> {
            repository.save(mapper.map(clientId, spec, tokenSettings, clientSettings, passwordEncoder));
            clientCatalog.upsertClientPolicy(clientId, spec);
        });
        return repository;
    }

    @Bean
    OAuth2AuthorizationService authorizationService(
            JdbcOperations jdbcOperations,
            RegisteredClientRepository registeredClientRepository
    ) {
        return new JdbcOAuth2AuthorizationService(jdbcOperations, registeredClientRepository);
    }

    @Bean
    OAuth2AuthorizationConsentService authorizationConsentService(
            JdbcOperations jdbcOperations,
            RegisteredClientRepository registeredClientRepository
    ) {
        return new JdbcOAuth2AuthorizationConsentService(jdbcOperations, registeredClientRepository);
    }
}
