package com.boot.agent.security.internal;

import com.boot.agent.security.api.ClientSecurityProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.client.AuthorizedClientServiceOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProvider;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Configures web security (public Chat API + Web UI, authenticated admin/operator APIs)
 * and a headless {@link AuthorizedClientServiceOAuth2AuthorizedClientManager}
 * that works at startup initialization and virtual threads without a Servlet request.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties(ClientSecurityProperties.class)
class ClientSecurityConfiguration {

    private final String[] URLS = {
            "/",
            "/index.html",
            "/favicon.ico",
            "/api/v1/chat",
            "/api/v1/chat/**",
            "/actuator/health/**",
            "/actuator/info"
    };

    @Bean
    SecurityFilterChain clientSecurityFilterChain(HttpSecurity http) {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(headers -> headers
                        .contentTypeOptions(Customizer.withDefaults())
                        .frameOptions(HeadersConfigurer.FrameOptionsConfig::deny))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(URLS)
                        .permitAll()
                        .requestMatchers("/api/v1/admin/**", "/actuator/**")
                        .authenticated()
                        .anyRequest()
                        .authenticated())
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
        if (registrations == null || clientService == null) return _ -> null;
        OAuth2AuthorizedClientProvider provider = OAuth2AuthorizedClientProviderBuilder.builder()
                .clientCredentials()
                .refreshToken()
                .build();
        var manager = new AuthorizedClientServiceOAuth2AuthorizedClientManager(registrations, clientService);
        manager.setAuthorizedClientProvider(provider);
        return manager;
    }
}
