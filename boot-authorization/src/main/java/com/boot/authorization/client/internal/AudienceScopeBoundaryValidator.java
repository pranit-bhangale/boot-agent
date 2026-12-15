package com.boot.authorization.client.internal;

import com.boot.authorization.shared.api.AuthServerProperties;
import com.boot.authorization.shared.api.AuthServerProperties.ClientSpec;
import com.boot.authorization.shared.api.AuthServerProperties.ResourceServerSpec;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Enforces that every client's audiences exist in {@code boot.auth.resource-servers}
 * and every declared scope matches at least one allowed resource-server scope prefix.
 */
@Component
class AudienceScopeBoundaryValidator implements ClientPolicyValidator {

    @Override
    public void validate(String clientId, ClientSpec spec, AuthServerProperties properties) {
        Map<String, ResourceServerSpec> resourceServers = properties.resourceServers();
        List<String> allowedPrefixes = spec.audiences()
                .stream()
                .map(audience -> {
                    ResourceServerSpec rs = resourceServers.get(audience);
                    if (rs == null) {
                        throw new IllegalStateException("""
                                OAuth2 client '%s' references unknown audience '%s' \
                                not declared in boot.auth.resource-servers\
                                """.formatted(clientId, audience));
                    }
                    return rs.scopePrefix();
                })
                .toList();
        for (String scope : spec.scopes()) {
            boolean matchesAudience = allowedPrefixes.stream().anyMatch(scope::startsWith);
            if (!matchesAudience) {
                throw new IllegalStateException("""
                        OAuth2 client '%s' declares scope '%s' \
                        which does not match any scope-prefix of its audiences %s\
                        """.formatted(clientId, scope, spec.audiences()));
            }
        }
    }
}
