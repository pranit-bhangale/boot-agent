package com.boot.agent.security.internal;

import com.boot.agent.security.api.ClientSecurityProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.client.AuthorizedClientServiceOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProvider;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Configures local HTTP security and a headless {@link AuthorizedClientServiceOAuth2AuthorizedClientManager}
 * that works from Shell commands, startup initialization, and virtual threads without a Servlet request.
 */
@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(ClientSecurityProperties.class)
class ClientSecurityConfiguration {

    @Bean
    SecurityFilterChain clientSecurityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
                        .anyRequest().authenticated()
                )
                .httpBasic(Customizer.withDefaults())
                .build();
    }

    @Bean
    @Primary
    OAuth2AuthorizedClientManager authorizedClientManager(
            ObjectProvider<ClientRegistrationRepository> clientRegistrationsProvider,
            ObjectProvider<OAuth2AuthorizedClientService> authorizedClientServiceProvider
    ) {
        ClientRegistrationRepository registrations = clientRegistrationsProvider.getIfAvailable();
        OAuth2AuthorizedClientService clientService = authorizedClientServiceProvider.getIfAvailable();
        if (registrations == null || clientService == null) {
            return authorizeRequest -> null;
        }
        OAuth2AuthorizedClientProvider provider = OAuth2AuthorizedClientProviderBuilder.builder()
                .clientCredentials()
                .refreshToken()
                .build();
        var manager = new AuthorizedClientServiceOAuth2AuthorizedClientManager(registrations, clientService);
        manager.setAuthorizedClientProvider(provider);
        return manager;
    }
}
