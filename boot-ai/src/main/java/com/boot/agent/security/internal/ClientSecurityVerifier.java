package com.boot.agent.security.internal;

import com.boot.agent.security.api.ClientSecurityProperties;
import jakarta.annotation.PostConstruct;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Startup security configuration verifier for {@code boot-ai}, enforcing HTTPS and non-localhost
 * OAuth2 endpoints outside {@code local}/{@code test}/{@code docker} profiles.
 */
@Component
class ClientSecurityVerifier {

    private final ClientSecurityProperties p;
    private final boolean relaxed;

    ClientSecurityVerifier(ClientSecurityProperties p, Environment env) {
        this.p = p;
        this.relaxed = env.acceptsProfiles(Profiles.of("local", "test", "docker"));
    }

    @PostConstruct
    void verify() {
        List<String> errors = new ArrayList<>();
        if (p.jwkSetUri() == null || p.jwkSetUri().isBlank()) {
            errors.add("jwk-set-uri must not be blank");
        } else {
            checkUrl("jwk-set-uri", p.jwkSetUri(), errors);
        }
        checkUrl("issuer-uri", p.issuerUri(), errors);
        if (p.clockSkew().isNegative() || p.clockSkew().compareTo(Duration.ofMinutes(2)) > 0) {
            errors.add("clock-skew must be between 0 and 2 minutes");
        }
        if (p.allowedClientIds().stream().distinct().count() != p.allowedClientIds().size()) {
            errors.add("allowed-client-ids contains duplicates");
        }
        if (!errors.isEmpty()) {
            throw new IllegalStateException("""
                    Invalid boot.agent.security configuration (%d problem(s)):
                     - %s\
                    """.formatted(errors.size(), String.join("\n - ", errors)));
        }
    }

    private void checkUrl(String name, String value, List<String> errors) {
        try {
            URI uri = URI.create(value);
            if (uri.getHost() == null) {
                errors.add("%s has no host".formatted(name));
                return;
            }
            if (!relaxed) {
                if (!"https".equalsIgnoreCase(uri.getScheme())) {
                    errors.add("%s must use https outside local/test/docker".formatted(name));
                }
                if (uri.getHost().equals("localhost") || uri.getHost().equals("127.0.0.1")) {
                    errors.add("%s must not be localhost outside local/test/docker".formatted(name));
                }
            }
        } catch (IllegalArgumentException e) {
            errors.add("%s is not a valid URI".formatted(name));
        }
    }
}
