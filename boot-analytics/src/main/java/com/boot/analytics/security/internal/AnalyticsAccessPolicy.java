package com.boot.analytics.security.internal;

import com.boot.analytics.shared.api.AnalyticsScopes;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

/**
 * Named authorization policy evaluating read access to {@code boot-analytics} endpoints.
 * Permits either an OAuth2 JWT carrying both {@code ROLE_ADMIN} and {@code SCOPE_analytics:read},
 * or an HTTP Basic authenticated admin user carrying {@code ROLE_ADMIN}.
 */
@Component("analyticsAccessPolicy")
public class AnalyticsAccessPolicy {

    public boolean canRead(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) return false;
        boolean hasAdminRole = hasAuthority(authentication, "ROLE_ADMIN");
        if (!hasAdminRole) return false;
        if (authentication instanceof UsernamePasswordAuthenticationToken) return true;
        return hasAuthority(authentication, AnalyticsScopes.ANALYTICS_READ);
    }

    private static boolean hasAuthority(Authentication authentication, String expected) {
        for (GrantedAuthority authority : authentication.getAuthorities()) {
            if (expected.equals(authority.getAuthority())) return true;
        }
        return false;
    }
}
