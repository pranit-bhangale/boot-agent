package com.boot.analytics.security.internal;

import jakarta.annotation.PostConstruct;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@Component
class AnalyticsSecurityVerifier {

    private final AnalyticsSecurityProperties p;
    private final boolean relaxed;

    AnalyticsSecurityVerifier(AnalyticsSecurityProperties p, Environment env) {
        this.p = p;
        this.relaxed = env.acceptsProfiles(Profiles.of("local", "test", "docker"));
    }

    @PostConstruct
    void verify() {
        List<String> errors = new ArrayList<>();
        if (p.hasJwkSetUri() == p.hasPublicKeyPath()) {
            errors.add("configure exactly one of jwk-set-uri or public-key-path");
        }
        checkUrl("issuer-uri", p.issuerUri(), errors);
        if (p.hasJwkSetUri()) checkUrl("jwk-set-uri", p.jwkSetUri(), errors);
        if (p.hasPublicKeyPath()) {
            if (!relaxed) {
                errors.add("public-key-path is only allowed in local/test (a pinned key breaks rotation); use jwk-set-uri");
            } else if (!Files.isReadable(Path.of(p.publicKeyPath()))) {
                errors.add("public-key-path points to a missing or unreadable file");
            }
        }
        if (p.clockSkew().isNegative() || p.clockSkew().compareTo(Duration.ofMinutes(2)) > 0) {
            errors.add("clock-skew must be between 0 and 2 minutes");
        }
        if (p.allowedClientIds().stream().distinct().count() != p.allowedClientIds().size()) {
            errors.add("allowed-client-ids contains duplicates");
        }
        if (!errors.isEmpty()) {
            throw new IllegalStateException("""
                    Invalid boot.analytics.security configuration (%d problem(s)):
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
                    errors.add("%s must use https outside local/test".formatted(name));
                }
                if (uri.getHost().equals("localhost") || uri.getHost().equals("127.0.0.1")) {
                    errors.add("%s must not be localhost outside local/test".formatted(name));
                }
            }
        } catch (IllegalArgumentException e) {
            errors.add("%s is not a valid URI".formatted(name));
        }
    }
}
