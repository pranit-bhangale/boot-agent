package com.boot.authorization.token.internal;

import com.boot.authorization.shared.api.AuthServerProperties.JwkSpec;
import com.nimbusds.jose.jwk.RSAKey;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;

/**
 * Parses the RSA signing keypair from inline PEM configuration properties.
 */
@Slf4j
@Order(2)
@Component
class InlinePemKeySource implements KeySourceStrategy {

    @Override
    public boolean supports(JwkSpec jwk) {
        return jwk != null && jwk.hasInlinePem();
    }

    @Override
    public RSAKey load(JwkSpec jwk) {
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
}
