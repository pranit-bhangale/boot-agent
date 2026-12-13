package com.boot.analytics.security.internal;

import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import org.springframework.beans.factory.annotation.Value;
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
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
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
import org.springframework.security.provisioning.JdbcUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.firewall.HttpFirewall;
import org.springframework.security.web.firewall.StrictHttpFirewall;

import javax.sql.DataSource;
import java.net.MalformedURLException;
import java.net.URI;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Stateless OAuth2 Resource Server + HTTP Basic admin security for {@code boot-analytics}.
 * Validates RS256 JWTs ({@code iss}, expiry, {@code aud=boot-analytics}, and {@code allowed-client-ids})
 * via composable {@link OAuth2TokenValidator} beans and enforces {@code ROLE_ADMIN} access.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties(AnalyticsSecurityProperties.class)
class AnalyticsSecurityConfiguration {

    private static final String[] URLS = {
            "/",
            "/index.html",
            "/favicon.ico",
            "/actuator/health/**",
            "/actuator/info",
    };

    @Bean
    SecurityFilterChain analyticsSecurityFilterChain(HttpSecurity http) {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(headers -> headers
                        .contentTypeOptions(Customizer.withDefaults())
                        .frameOptions(HeadersConfigurer.FrameOptionsConfig::deny))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(URLS)
                        .permitAll()
                        .requestMatchers("/api/v1/analytics/**", "/actuator/**")
                        .hasRole("ADMIN")
                        .anyRequest()
                        .authenticated())
                .httpBasic(Customizer.withDefaults())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(analyticsJwtAuthenticationConverter())))
                .build();
    }

    @Bean
    JwtAuthenticationConverter analyticsJwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter scopesConverter = new JwtGrantedAuthoritiesConverter();
        scopesConverter.setAuthorityPrefix("SCOPE_");
        scopesConverter.setAuthoritiesClaimName("scope");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            Collection<GrantedAuthority> scopeAuthorities = scopesConverter.convert(jwt);
            Set<GrantedAuthority> authorities = new LinkedHashSet<>(scopeAuthorities);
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
    PasswordEncoder analyticsPasswordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    UserDetailsService analyticsUserDetailsService(
            DataSource dataSource,
            @Value("${spring.security.user.name:}") String username,
            @Value("${spring.security.user.password:}") String password,
            @Value("${spring.security.user.roles:ADMIN}") List<String> roles,
            PasswordEncoder passwordEncoder
    ) {
        JdbcUserDetailsManager manager = new JdbcUserDetailsManager(dataSource);
        if (username != null && !username.isBlank() && password != null && !password.isBlank()) {
            String[] normalizedRoles = roles.stream()
                    .filter(Objects::nonNull)
                    .map(String::trim)
                    .filter(r -> !r.isEmpty())
                    .map(r -> r.startsWith("ROLE_") ? r.substring("ROLE_".length()) : r)
                    .toArray(String[]::new);
            UserDetails admin = User.builder()
                    .username(username.trim())
                    .password(passwordEncoder.encode(password))
                    .roles(normalizedRoles.length > 0 ? normalizedRoles : new String[]{"ADMIN"})
                    .build();
            if (manager.userExists(admin.getUsername())) {
                manager.updateUser(admin);
            } else {
                manager.createUser(admin);
            }
        }
        return manager;
    }

    @Bean
    OAuth2TokenValidator<Jwt> analyticsTimestampValidator(AnalyticsSecurityProperties properties) {
        return new JwtTimestampValidator(properties.clockSkew());
    }

    @Bean
    OAuth2TokenValidator<Jwt> analyticsIssuerValidator(AnalyticsSecurityProperties properties) {
        return new JwtIssuerValidator(properties.issuerUri());
    }

    @Bean
    OAuth2TokenValidator<Jwt> analyticsAudienceValidator(AnalyticsSecurityProperties properties) {
        return new JwtAudienceValidator(properties.expectedAudience());
    }

    @Bean
    OAuth2TokenValidator<Jwt> analyticsAllowedClientValidator(AnalyticsSecurityProperties properties) {
        return allowedClientValidator(properties.allowedClientIds());
    }

    static OAuth2TokenValidator<Jwt> allowedClientValidator(Collection<String> allowedClientIds) {
        Set<String> allowed = Set.copyOf(allowedClientIds);
        return jwt -> {
            String azp = jwt.getClaimAsString("azp");
            String clientId = jwt.getClaimAsString("client_id");
            String effective = (azp != null && !azp.isBlank()) ? azp : clientId;
            if (effective != null && allowed.contains(effective)) return OAuth2TokenValidatorResult.success();
            return OAuth2TokenValidatorResult.failure(new OAuth2Error(
                    OAuth2ErrorCodes.INVALID_TOKEN,
                    "JWT client_id/azp is not in boot.analytics.security.allowed-client-ids",
                    null
            ));
        };
    }

    @Bean
    @ConditionalOnMissingBean
    JwtDecoder analyticsJwtDecoder(
            AnalyticsSecurityProperties properties, List<OAuth2TokenValidator<Jwt>> validators
    ) {
        NimbusJwtDecoder decoder = buildDecoder(properties);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(validators));
        return decoder;
    }

    private static NimbusJwtDecoder buildDecoder(AnalyticsSecurityProperties properties) {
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
                    Invalid boot.analytics.security.jwk-set-uri: %s\
                    """.formatted(properties.jwkSetUri()), ex);
        }
    }
}
