package com.boot.authorization.token.internal;

import com.nimbusds.jose.jwk.RSAKey;

/**
 * Strategy interface for supplying the RSA signing keypair used by {@code boot-authorization}.
 */
interface RsaKeyProvider {

    RSAKey resolveSigningKey();
}
