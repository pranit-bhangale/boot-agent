package com.boot.authorization.token.internal;

import com.boot.authorization.shared.api.AuthServerProperties;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Production {@link RsaKeyProvider} supporting:
 * <ol>
 *     <li>{@code .pem} file or {@code classpath:} paths ({@code boot.auth.jwk.public-key-path} / {@code private-key-path})</li>
 *     <li>Inline PEM content ({@code boot.auth.jwk.public-key-pem} / {@code private-key-pem})</li>
 *     <li>Ephemeral RSA-2048 generation for local development when {@code allowEphemeral=true}</li>
 * </ol>
 * Caches the resolved signing key in an {@link AtomicReference} for lock-free thread-safe reuse.
 */
@Slf4j
@Component
class ConfigurableRsaKeyProvider implements RsaKeyProvider {

    private final AuthServerProperties properties;
    private final AtomicReference<RSAKey> cachedKey = new AtomicReference<>();

    ConfigurableRsaKeyProvider(AuthServerProperties properties) {
        this.properties = properties;
    }

    @Override
    public RSAKey resolveSigningKey() {
        RSAKey existing = this.cachedKey.get();
        if (existing != null) {
            return existing;
        }
        RSAKey loaded = loadOrGenerateKey();
        this.cachedKey.compareAndSet(null, loaded);
        return this.cachedKey.get();
    }

    private RSAKey loadOrGenerateKey() {
        AuthServerProperties.JwkSpec jwk = this.properties.jwk();
        if (jwk != null && jwk.hasPemPaths()) {
            log.info("[AUTH-JWK] [PEM-PATH] Loading RSA signing keypair from configured .pem paths (keyId={})", jwk.keyId());
            RSAPublicKey publicKey = KeyLoader.loadPublicKey(jwk.publicKeyPath());
            RSAPrivateKey privateKey = KeyLoader.loadPrivateKey(jwk.privateKeyPath());
            return new RSAKey.Builder(publicKey)
                    .privateKey(privateKey)
                    .keyID(jwk.keyId())
                    .build();
        }
        if (jwk != null && jwk.hasInlinePem()) {
            try {
                log.info("[AUTH-JWK] [PEM-INLINE] Loading RSA signing keypair from inline PEM config (keyId={})", jwk.keyId());
                RSAPublicKey publicKey = KeyLoader.parsePublicKey(jwk.publicKeyPem());
                RSAPrivateKey privateKey = KeyLoader.parsePrivateKey(jwk.privateKeyPem());
                return new RSAKey.Builder(publicKey)
                        .privateKey(privateKey)
                        .keyID(jwk.keyId())
                        .build();
            } catch (Exception ex) {
                throw new IllegalStateException("Invalid inline RSA PEM key material in boot.auth.jwk", ex);
            }
        }
        if (jwk != null && !jwk.allowEphemeral()) {
            throw new IllegalStateException(
                    "No RSA signing keys configured under boot.auth.jwk and ephemeral key generation is disabled.");
        }
        String keyId = jwk != null ? jwk.keyId() : "boot-auth-rsa-ephemeral";
        log.warn("[AUTH-JWK] [EPHEMERAL] No .pem key paths configured under boot.auth.jwk; generating ephemeral RSA-2048 keypair.");
        try {
            return new RSAKeyGenerator(2048)
                    .keyID(keyId)
                    .generate();
        } catch (JOSEException ex) {
            throw new IllegalStateException("Failed to generate RSA signing key", ex);
        }
    }
}
