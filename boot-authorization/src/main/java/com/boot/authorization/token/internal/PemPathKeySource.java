package com.boot.authorization.token.internal;

import com.boot.authorization.shared.api.AuthServerProperties.JwkSpec;
import com.nimbusds.jose.jwk.RSAKey;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;

/**
 * Loads the RSA signing keypair from configured {@code .pem} filesystem or {@code classpath:} paths.
 */
@Slf4j
@Order(1)
@Component
class PemPathKeySource implements KeySourceStrategy {

    @Override
    public boolean supports(JwkSpec jwk) {
        return jwk != null && jwk.hasPemPaths();
    }

    @Override
    public RSAKey load(JwkSpec jwk) {
        log.info("[AUTH-JWK] [PEM-PATH] Loading RSA signing keypair from configured .pem paths (keyId={})", jwk.keyId());
        RSAPublicKey publicKey = KeyLoader.loadPublicKey(jwk.publicKeyPath());
        RSAPrivateKey privateKey = KeyLoader.loadPrivateKey(jwk.privateKeyPath());
        return new RSAKey.Builder(publicKey)
                .privateKey(privateKey)
                .keyID(jwk.keyId())
                .build();
    }
}
