package com.boot.authorization.token.internal;

import com.boot.authorization.shared.api.AuthServerProperties;
import com.nimbusds.jose.jwk.RSAKey;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Production {@link KeyProvider} delegating RSA signing key resolution to an ordered chain
 * of {@link KeySourceStrategy} beans and caching the resolved key in an {@link AtomicReference}.
 */
@Component
class ConfigurableKeyProvider implements KeyProvider {

    private final AuthServerProperties properties;
    private final List<KeySourceStrategy> keySources;
    private final AtomicReference<RSAKey> cachedKey = new AtomicReference<>();

    ConfigurableKeyProvider(AuthServerProperties properties, List<KeySourceStrategy> keySources) {
        this.properties = properties;
        this.keySources = keySources;
    }

    @Override
    public RSAKey resolveSigningKey() {
        RSAKey existing = this.cachedKey.get();
        if (existing != null) {
            return existing;
        }
        RSAKey loaded = loadKey();
        this.cachedKey.compareAndSet(null, loaded);
        return this.cachedKey.get();
    }

    private RSAKey loadKey() {
        AuthServerProperties.JwkSpec jwk = this.properties.jwk();
        if (jwk != null && jwk.isPartial()) {
            throw new IllegalStateException(
                    "Partial RSA key configuration under boot.auth.jwk: both public and private keys must be provided together.");
        }
        return this.keySources.stream()
                .filter(source -> source.supports(jwk))
                .findFirst()
                .map(source -> source.load(jwk))
                .orElseThrow(() -> new IllegalStateException(
                        "No RSA signing keys configured under boot.auth.jwk and ephemeral key generation is disabled."));
    }
}
