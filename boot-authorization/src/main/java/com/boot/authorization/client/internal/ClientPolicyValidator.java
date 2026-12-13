package com.boot.authorization.client.internal;

import com.boot.authorization.shared.api.AuthServerProperties;
import com.boot.authorization.shared.api.AuthServerProperties.ClientSpec;

/**
 * Strategy contract for validating configured OAuth2 client specifications before registration.
 */
interface ClientPolicyValidator {

    void validate(String clientId, ClientSpec spec, AuthServerProperties properties);
}
