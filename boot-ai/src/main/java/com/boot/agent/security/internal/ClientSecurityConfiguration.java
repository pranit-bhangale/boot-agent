package com.boot.agent.security.internal;

import com.boot.agent.security.api.ClientSecurityProperties;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.AuthorizedClientServiceOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.JdbcOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProvider;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

import java.net.MalformedURLException;
import java.net.URI;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Configures web security (public Chat API + Web UI, OAuth2 JWT-protected operator APIs
 * requiring {@code ROLE_ADMIN} and {@code ai-admin:*} scopes) and a PostgreSQL-backed
 * {@link AuthorizedClientServiceOAuth2AuthorizedClientManager} for outbound MCP calls.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties(ClientSecurityProperties.class)
class ClientSecurityConfiguration {

    private static final String[] URLS = {
            "/",
            "/index.html",
            "/favicon.ico",
            "/api/v1/chat",
            "/api/v1/chat/**",
            "/actuator/health/**",
            "/actuator/info",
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
                        .hasRole("ADMIN")
                        .anyRequest()
                        .authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(agentJwtAuthenticationConverter())))
                .build();
    }

    @Bean
    OAuth2TokenValidator<Jwt> agentTimestampValidator(ClientSecurityProperties properties) {
        return new JwtTimestampValidator(properties.clockSkew());
    }

    @Bean
    OAuth2TokenValidator<Jwt> agentIssuerValidator(ClientSecurityProperties properties) {
        return new JwtIssuerValidator(properties.issuerUri());
    }

    @Bean
    OAuth2TokenValidator<Jwt> agentAudienceValidator(ClientSecurityProperties properties) {
        return new JwtAudienceValidator(properties.expectedAudience());
    }

    @Bean
    OAuth2TokenValidator<Jwt> agentAllowedClientValidator(ClientSecurityProperties properties) {
        return allowedClientValidator(properties.allowedClientIds());
    }

    @Bean
    @ConditionalOnMissingBean
    JwtDecoder agentJwtDecoder(ClientSecurityProperties properties, List<OAuth2TokenValidator<Jwt>> validators) {
        try {
            DefaultResourceRetriever resourceRetriever = new DefaultResourceRetriever(
                    Math.toIntExact(properties.jwksConnectTimeout().toMillis()),
                    Math.toIntExact(properties.jwksReadTimeout().toMillis())
            );
            JWKSource<SecurityContext> jwkSource = JWKSourceBuilder
                    .create(URI.create(properties.jwkSetUri()).toURL(), resourceRetriever)
                    .build();
            NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSource(jwkSource).build();
            decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(validators));
            return decoder;
        } catch (MalformedURLException ex) {
            throw new IllegalStateException("""
                    Invalid boot.agent.security.jwk-set-uri: %s\
                    """.formatted(properties.jwkSetUri()), ex);
        }
    }

    @Bean
    JwtAuthenticationConverter agentJwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter scopesConverter = new JwtGrantedAuthoritiesConverter();
        scopesConverter.setAuthorityPrefix("SCOPE_");
        scopesConverter.setAuthoritiesClaimName("scope");

        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            Collection<GrantedAuthority> scopeAuthorities = scopesConverter.convert(jwt);
            Set<GrantedAuthority> authorities = scopeAuthorities != null
                    ? new LinkedHashSet<>(scopeAuthorities)
                    : new LinkedHashSet<>();
            Object rolesClaim = jwt.getClaims().get("roles");
            if (rolesClaim instanceof Collection<?> roles) {
                for (Object role : roles) {
                    if (role != null) {
                        String normalized = role.toString().trim().toUpperCase(Locale.ROOT);
                        if (!normalized.isEmpty()) {
                            authorities.add(new SimpleGrantedAuthority(
                                    normalized.startsWith("ROLE_") ? normalized : "ROLE_%s".formatted(normalized)
                            ));
                        }
                    }
                }
            }
            return authorities;
        });
        return converter;
    }

    static OAuth2TokenValidator<Jwt> allowedClientValidator(Collection<String> allowedClientIds) {
        Set<String> allowed = Set.copyOf(allowedClientIds);
        return jwt -> {
            String azp = jwt.getClaimAsString("azp");
            String clientId = jwt.getClaimAsString("client_id");
            String effective = (azp != null && !azp.isBlank()) ? azp : clientId;
            if (effective != null && allowed.contains(effective)) {
                return OAuth2TokenValidatorResult.success();
            }
            return OAuth2TokenValidatorResult.failure(new OAuth2Error(
                    OAuth2ErrorCodes.INVALID_TOKEN,
                    "JWT client_id/azp is not in boot.agent.security.allowed-client-ids",
                    null
            ));
        };
    }

    @Bean
    @ConditionalOnBean(ClientRegistrationRepository.class)
    OAuth2AuthorizedClientService authorizedClientService(
            JdbcOperations jdbcOperations,
            ClientRegistrationRepository clientRegistrationRepository
    ) {
        return new JdbcOAuth2AuthorizedClientService(jdbcOperations, clientRegistrationRepository);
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
