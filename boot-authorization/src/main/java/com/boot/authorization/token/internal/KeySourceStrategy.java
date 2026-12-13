package com.boot.authorization.token.internal;

import com.boot.authorization.shared.api.AuthServerProperties.JwkSpec;
import com.nimbusds.jose.jwk.RSAKey;

/**
 * Strategy contract for loading or generating the authorization server's RSA signing key.
 */
interface KeySourceStrategy {

    boolean supports(JwkSpec jwk);

    RSAKey load(JwkSpec jwk);
}
