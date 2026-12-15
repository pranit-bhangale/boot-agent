package com.boot.mcp.security.internal;

import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.security.api.CallerContextResolver;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Extracts {@link CallerContext} from Spring Security's {@link SecurityContextHolder}.
 */
@Component
class JwtCallerContextResolver implements CallerContextResolver {

    private static String firstNonBlank(String... candidates) {
        for (String c : candidates) {
            if (c != null && !c.isBlank()) return c;
        }
        return "unknown";
    }

    private static String normalizeRole(String raw) {
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        return upper.startsWith("ROLE_") ? upper : "ROLE_%s".formatted(upper);
    }

    @Override
    public CallerContext resolveCurrent() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) return CallerContext.ANONYMOUS;
        Set<String> scopes = new LinkedHashSet<>();
        Set<String> roles = new LinkedHashSet<>();
        for (GrantedAuthority authority : auth.getAuthorities()) {
            String value = authority.getAuthority();
            if (value == null) continue;
            if (value.startsWith("SCOPE_")) scopes.add(value);
            else if (value.startsWith("ROLE_")) roles.add(value);
        }
        String subject = auth.getName();
        String clientId = "unknown";
        String tenantId = "default";
        if (auth instanceof JwtAuthenticationToken jwtAuth) {
            Jwt jwt = jwtAuth.getToken();
            subject = jwt.getSubject() != null ? jwt.getSubject() : subject;
            clientId = firstNonBlank(jwt.getClaimAsString("azp"), jwt.getClaimAsString("client_id"), subject);
            tenantId = firstNonBlank(jwt.getClaimAsString("tenant_id"), "default");
            Object rolesClaim = jwt.getClaims().get("roles");
            if (rolesClaim instanceof Collection<?> col) {
                for (Object r : col) {
                    if (r != null && !r.toString().isBlank()) {
                        roles.add(normalizeRole(r.toString()));
                    }
                }
            }
        }
        return CallerContext.builder()
                .subject(subject)
                .clientId(clientId)
                .tenantId(tenantId)
                .scopes(scopes)
                .roles(roles)
                .authenticated(true)
                .build();
    }
}
