package com.boot.agent.security.internal;

import com.boot.agent.security.api.TokenProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Thread-safe OAuth2 {@code client_credentials} token service using {@link AtomicReference}
 * immutable token snapshots and per-registration {@link ReentrantLock} single-flight refresh
 * so concurrent virtual threads never stampede {@code auth-server/oauth2/token}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
class OAuth2TokenService implements TokenProvider {

    private static final String SERVICE_PRINCIPAL = "boot-ai";
    private static final Duration REFRESH_SKEW = Duration.ofSeconds(30);

    private final ObjectProvider<OAuth2AuthorizedClientManager> managerProvider;
    private final AtomicReference<Map<String, OAuth2AccessToken>> tokenCache = new AtomicReference<>(Map.of());
    private final AtomicReference<Map<String, ReentrantLock>> refreshLocks = new AtomicReference<>(Map.of());

    @Override
    public Optional<String> resolveBearerToken(String registrationId) {
        OAuth2AccessToken cached = this.tokenCache.get().get(registrationId);
        if (isUsable(cached)) return Optional.of(cached.getTokenValue());
        ReentrantLock lock = lockFor(registrationId);
        lock.lock();
        try {
            OAuth2AccessToken rechecked = this.tokenCache.get().get(registrationId);
            if (isUsable(rechecked)) return Optional.of(rechecked.getTokenValue());
            OAuth2AuthorizedClient client = authorizeFresh(registrationId);
            if (client == null) return Optional.empty();
            cacheToken(registrationId, client.getAccessToken());
            return Optional.of(client.getAccessToken().getTokenValue());
        } catch (Exception ex) {
            log.warn("[SECURITY] [OAUTH2-TOKEN-ERROR] registration={}, reason={}", registrationId, ex.getMessage());
            return Optional.empty();
        } finally {
            lock.unlock();
        }
    }

    private static boolean isUsable(OAuth2AccessToken token) {
        if (token == null) return false;
        Instant expiresAt = token.getExpiresAt();
        return expiresAt == null || Instant.now().plus(REFRESH_SKEW).isBefore(expiresAt);
    }

    private ReentrantLock lockFor(String registrationId) {
        ReentrantLock existing = this.refreshLocks.get().get(registrationId);
        if (existing != null) return existing;
        Map<String, ReentrantLock> updated = this.refreshLocks.updateAndGet(current -> {
            if (current.containsKey(registrationId)) return current;
            Map<String, ReentrantLock> next = new HashMap<>(current);
            next.put(registrationId, new ReentrantLock());
            return Collections.unmodifiableMap(next);
        });
        return updated.get(registrationId);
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

    private void cacheToken(String registrationId, OAuth2AccessToken token) {
        this.tokenCache.updateAndGet(current -> {
            Map<String, OAuth2AccessToken> next = new HashMap<>(current);
            next.put(registrationId, token);
            return Collections.unmodifiableMap(next);
        });
    }

    @Override
    public TokenStatus getTokenStatus(String registrationId) {
        try {
            OAuth2AccessToken cached = this.tokenCache.get().get(registrationId);
            if (isUsable(cached)) {
                return new TokenStatus(
                        registrationId, true, SERVICE_PRINCIPAL,
                        cached.getScopes(), cached.getExpiresAt(),
                        "Active cached OAuth2 Bearer token."
                );
            }
            OAuth2AuthorizedClient client = authorizeFresh(registrationId);
            if (client == null) {
                return new TokenStatus(
                        registrationId, false, SERVICE_PRINCIPAL, Set.of(), null,
                        "No active token returned by authorization server."
                );
            }
            OAuth2AccessToken token = client.getAccessToken();
            cacheToken(registrationId, token);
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
