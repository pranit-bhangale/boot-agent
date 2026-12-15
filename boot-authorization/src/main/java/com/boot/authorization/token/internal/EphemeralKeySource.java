package com.boot.authorization.token.internal;

import com.boot.authorization.shared.api.AuthServerProperties.JwkSpec;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Generates an ephemeral RSA-2048 keypair for local/test usage when explicitly enabled.
 */
@Slf4j
@Order(3)
@Component
class EphemeralKeySource implements KeySourceStrategy {

    @Override
    public boolean supports(JwkSpec jwk) {
        return jwk == null || jwk.allowEphemeral();
    }

    @Override
    public RSAKey load(JwkSpec jwk) {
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
