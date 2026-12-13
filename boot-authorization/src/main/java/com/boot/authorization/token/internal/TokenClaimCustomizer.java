package com.boot.authorization.token.internal;

import com.boot.authorization.client.api.RegisteredClientDescriptor;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;

/**
 * Extensible strategy for enriching issued access JWT claims for a registered client.
 */
interface TokenClaimCustomizer {

    void customize(JwtEncodingContext context, RegisteredClientDescriptor descriptor);
}
