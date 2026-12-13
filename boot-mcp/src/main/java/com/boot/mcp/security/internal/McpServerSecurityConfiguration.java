package com.boot.mcp.security.internal;

import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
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
 * Stateless OAuth2 Resource Server security for {@code boot-mcp}.
 * Validates JWT signatures using either a configured {@code .pem} public key path or
 * cached JWKS keys fetched from {@code boot-authorization}, plus composable {@link OAuth2TokenValidator} beans.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties(McpSecurityProperties.class)
class McpServerSecurityConfiguration {

    private static final String[] URLS = {
            "/actuator/health/**",
            "/actuator/info",
    };

    @Bean
    SecurityFilterChain mcpSecurityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(URLS)
                        .permitAll()
                        .anyRequest().hasRole("AGENT_CLIENT"))
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())))
                .build();
    }

    @Bean
    OAuth2TokenValidator<Jwt> mcpTimestampValidator(McpSecurityProperties properties) {
        return new JwtTimestampValidator(properties.clockSkew());
    }

    @Bean
    OAuth2TokenValidator<Jwt> mcpIssuerValidator(McpSecurityProperties properties) {
        return new JwtIssuerValidator(properties.issuerUri());
    }

    @Bean
    OAuth2TokenValidator<Jwt> mcpAudienceValidator(McpSecurityProperties properties) {
        return new JwtAudienceValidator(properties.expectedAudience());
    }

    @Bean
    OAuth2TokenValidator<Jwt> mcpAllowedClientValidator(McpSecurityProperties properties) {
        return allowedClientValidator(properties.allowedClientIds());
    }

    @Bean
    @ConditionalOnMissingBean
    JwtDecoder mcpJwtDecoder(McpSecurityProperties properties, List<OAuth2TokenValidator<Jwt>> validators) {
        NimbusJwtDecoder decoder = buildDecoder(properties);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(validators));
        return decoder;
    }

    private static NimbusJwtDecoder buildDecoder(McpSecurityProperties properties) {
        if (properties.hasPublicKeyPath()) {
            return NimbusJwtDecoder.withPublicKey(KeyLoader.loadPublicKey(properties.publicKeyPath())).build();
        }
        try {
            DefaultResourceRetriever resourceRetriever = new DefaultResourceRetriever(
                    Math.toIntExact(properties.jwksConnectTimeout().toMillis()),
                    Math.toIntExact(properties.jwksReadTimeout().toMillis())
            );
            JWKSource<SecurityContext> jwkSource = JWKSourceBuilder
                    .create(URI.create(properties.jwkSetUri()).toURL(), resourceRetriever)
                    .build();
            return NimbusJwtDecoder.withJwkSource(jwkSource).build();
        } catch (MalformedURLException ex) {
            throw new IllegalStateException("""
                    Invalid boot.mcp.security.jwk-set-uri: %s\
                    """.formatted(properties.jwkSetUri()), ex);
        }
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
                    "JWT client_id/azp is not in boot.mcp.security.allowed-client-ids",
                    null
            ));
        };
    }

    @Bean
    JwtAuthenticationConverter jwtAuthenticationConverter() {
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
}
