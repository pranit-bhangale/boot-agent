package com.boot.analytics.security.internal;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.firewall.HttpFirewall;
import org.springframework.security.web.firewall.StrictHttpFirewall;

import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Stateless OAuth2 Resource Server security for {@code boot-analytics}.
 * Validates RS256 JWTs ({@code iss}, expiry, and {@code aud=boot-analytics}) and maps
 * both {@code scope} ({@code SCOPE_*}) and {@code roles} ({@code ROLE_*}) authorities.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties(AnalyticsSecurityProperties.class)
class AnalyticsSecurityConfiguration {

    @Bean
    SecurityFilterChain analyticsSecurityFilterChain(HttpSecurity http) {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(headers -> headers
                        .contentTypeOptions(Customizer.withDefaults())
                        .frameOptions(HeadersConfigurer.FrameOptionsConfig::deny)
                )
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health/**", "/actuator/info")
                        .permitAll()
                        .requestMatchers("/api/v1/analytics/**", "/actuator/**")
                        .authenticated()
                        .anyRequest()
                        .authenticated()
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(analyticsJwtAuthenticationConverter()))
                )
                .build();
    }

    @Bean
    JwtAuthenticationConverter analyticsJwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter scopesConverter = new JwtGrantedAuthoritiesConverter();
        scopesConverter.setAuthorityPrefix("SCOPE_");
        scopesConverter.setAuthoritiesClaimName("scope");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            Set<GrantedAuthority> authorities = new LinkedHashSet<>(scopesConverter.convert(jwt));
            Object rolesClaim = jwt.getClaims().get("roles");
            if (rolesClaim instanceof Collection<?> roles) {
                for (Object role : roles) {
                    if (role != null) {
                        String normalized = role.toString().trim().toUpperCase(Locale.ROOT);
                        if (!normalized.isEmpty()) {
                            authorities.add(new SimpleGrantedAuthority(
                                    normalized.startsWith("ROLE_") ? normalized : "ROLE_" + normalized
                            ));
                        }
                    }
                }
            }
            return authorities;
        });
        return converter;
    }

    @Bean
    HttpFirewall analyticsHttpFirewall() {
        StrictHttpFirewall firewall = new StrictHttpFirewall();
        Set<String> allowedMethods = new LinkedHashSet<>(Arrays.stream(HttpMethod.values())
                .map(HttpMethod::name)
                .toList());
        allowedMethods.add("QUERY");
        firewall.setAllowedHttpMethods(allowedMethods);
        return firewall;
    }

    @Bean
    @ConditionalOnMissingBean
    JwtDecoder analyticsJwtDecoder(AnalyticsSecurityProperties properties) {
        NimbusJwtDecoder decoder = properties.hasPublicKeyPath()
                ? NimbusJwtDecoder.withPublicKey(KeyLoader.loadPublicKey(properties.publicKeyPath())).build()
                : NimbusJwtDecoder.withJwkSetUri(properties.jwkSetUri()).build();
        OAuth2TokenValidator<Jwt> validator = new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(properties.issuerUri()),
                new JwtAudienceValidator(properties.expectedAudience())
        );
        decoder.setJwtValidator(validator);
        return decoder;
    }
}
