package com.boot.agent.security.internal;

import com.boot.agent.security.api.TokenProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Thread-safe OAuth2 {@code client_credentials} token service backed by PostgreSQL
 * ({@link OAuth2AuthorizedClientService}) with per-registration {@link ReentrantLock}
 * single-flight refresh so concurrent virtual threads never stampede {@code auth-server/oauth2/token}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
class OAuth2TokenService implements TokenProvider {

    private static final String SERVICE_PRINCIPAL = "boot-ai";
    private static final Duration REFRESH_SKEW = Duration.ofSeconds(30);

    private final ObjectProvider<OAuth2AuthorizedClientManager> managerProvider;
    private final ObjectProvider<OAuth2AuthorizedClientService> authorizedClientServiceProvider;
    private final ConcurrentHashMap<String, ReentrantLock> refreshLocks = new ConcurrentHashMap<>();

    @Override
    public Optional<String> resolveBearerToken(String registrationId) {
        OAuth2AccessToken persisted = loadPersistedToken(registrationId);
        if (isUsable(persisted)) {
            return Optional.of(persisted.getTokenValue());
        }
        ReentrantLock lock = this.refreshLocks.computeIfAbsent(registrationId, ignored -> new ReentrantLock());
        lock.lock();
        try {
            OAuth2AccessToken rechecked = loadPersistedToken(registrationId);
            if (isUsable(rechecked)) {
                return Optional.of(rechecked.getTokenValue());
            }
            OAuth2AuthorizedClient client = authorizeFresh(registrationId);
            if (client == null || client.getAccessToken() == null) {
                return Optional.empty();
            }
            return Optional.of(client.getAccessToken().getTokenValue());
        } catch (Exception ex) {
            log.warn("[SECURITY] [OAUTH2-TOKEN-ERROR] registration={}, reason={}", registrationId, ex.getMessage());
            return Optional.empty();
        } finally {
            lock.unlock();
        }
    }

    private OAuth2AccessToken loadPersistedToken(String registrationId) {
        OAuth2AuthorizedClientService service = this.authorizedClientServiceProvider.getIfAvailable();
        if (service == null) return null;
        OAuth2AuthorizedClient client = service.loadAuthorizedClient(registrationId, SERVICE_PRINCIPAL);
        return client != null ? client.getAccessToken() : null;
    }

    private static boolean isUsable(OAuth2AccessToken token) {
        if (token == null) return false;
        Instant expiresAt = token.getExpiresAt();
        return expiresAt == null || Instant.now().plus(REFRESH_SKEW).isBefore(expiresAt);
    }

    private OAuth2AuthorizedClient authorizeFresh(String registrationId) {
        OAuth2AuthorizedClientManager manager = this.managerProvider.getIfAvailable();
        if (manager == null) return null;
        OAuth2AuthorizeRequest request = OAuth2AuthorizeRequest
                .withClientRegistrationId(registrationId)
                .principal(SERVICE_PRINCIPAL)
                .build();
        return manager.authorize(request);
    }

    @Override
    public TokenStatus getTokenStatus(String registrationId) {
        try {
            OAuth2AccessToken persisted = loadPersistedToken(registrationId);
            if (isUsable(persisted)) {
                return new TokenStatus(
                        registrationId, true, SERVICE_PRINCIPAL,
                        persisted.getScopes(), persisted.getExpiresAt(),
                        "Active PostgreSQL-persisted OAuth2 Bearer token."
                );
            }
            OAuth2AuthorizedClient client = authorizeFresh(registrationId);
            if (client == null || client.getAccessToken() == null) {
                return new TokenStatus(
                        registrationId, false, SERVICE_PRINCIPAL, Set.of(), null,
                        "No active token returned by authorization server."
                );
            }
            OAuth2AccessToken token = client.getAccessToken();
            return new TokenStatus(
                    registrationId, true, client.getPrincipalName(),
                    token.getScopes(), token.getExpiresAt(),
                    "Active OAuth2 Bearer token acquired from auth-server."
            );
        } catch (Exception ex) {
            return new TokenStatus(
                    registrationId, false, SERVICE_PRINCIPAL,
                    Set.of(), null,
                    "Token acquisition failed: %s".formatted(ex.getMessage())
            );
        }
    }
}
