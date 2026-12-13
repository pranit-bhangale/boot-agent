package com.boot.mcp.connector.internal;

import com.boot.mcp.shared.api.JsonSupport;
import lombok.Builder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Distributed Redis TTL cache for connector responses with safe type-allowlisted JSON encoding,
 * plus an explicit bounded in-memory mode for isolated unit tests.
 */
@Slf4j
final class TtlCache<K, V> {

    private static final String KEY_PREFIX = "boot:mcp:cache:";
    private static final List<String> ALLOWED_TYPE_PREFIXES = List.of(
            "com.boot.mcp.",
            "java.lang.",
            "java.util."
    );

    private final AtomicReference<Map<K, Entry<V>>> snapshot = new AtomicReference<>(Map.of());
    private final Duration defaultTtl;
    private final int maxEntries;
    private final StringRedisTemplate redisTemplate;

    TtlCache(Duration defaultTtl, int maxEntries) {
        this(defaultTtl, maxEntries, null);
    }

    TtlCache(Duration defaultTtl, int maxEntries, StringRedisTemplate redisTemplate) {
        this.defaultTtl = defaultTtl;
        this.maxEntries = Math.max(1, maxEntries);
        this.redisTemplate = redisTemplate;
    }

    Optional<V> get(K key) {
        if (this.redisTemplate != null) {
            return getFromRedis(key);
        }
        return getLocal(key);
    }

    void put(K key, V value) {
        if (this.defaultTtl == null || this.defaultTtl.isZero() || this.defaultTtl.isNegative()) {
            return;
        }
        if (this.redisTemplate != null) {
            putToRedis(key, value);
            return;
        }
        putLocal(key, value);
    }

    int size() {
        return this.snapshot.get().size();
    }

    @SuppressWarnings("unchecked")
    private Optional<V> getFromRedis(K key) {
        String raw = this.redisTemplate.opsForValue().get(KEY_PREFIX + key);
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        try {
            CachedEnvelope envelope = JsonSupport.mapper().readValue(raw, CachedEnvelope.class);
            if (envelope == null || !isAllowedType(envelope.typeName())) {
                return Optional.empty();
            }
            Class<?> targetType = Class.forName(envelope.typeName());
            V value = (V) JsonSupport.mapper().readValue(envelope.payloadJson(), targetType);
            return Optional.ofNullable(value);
        } catch (Exception ex) {
            log.warn("[CACHE] [REDIS-READ-FAILED] key={}, reason={}", key, ex.getMessage());
            return Optional.empty();
        }
    }

    private void putToRedis(K key, V value) {
        if (value == null) return;
        String typeName = value.getClass().getName();
        if (!isAllowedType(typeName)) {
            log.warn("[CACHE] [SKIPPED-UNSAFE-TYPE] type={}", typeName);
            return;
        }
        try {
            CachedEnvelope envelope = CachedEnvelope.builder()
                    .typeName(typeName)
                    .payloadJson(JsonSupport.mapper().writeValueAsString(value))
                    .build();
            String serialized = JsonSupport.mapper().writeValueAsString(envelope);
            this.redisTemplate.opsForValue().set(KEY_PREFIX + key, serialized, this.defaultTtl);
        } catch (Exception ex) {
            log.warn("[CACHE] [REDIS-WRITE-FAILED] key={}, reason={}", key, ex.getMessage());
        }
    }

    private static boolean isAllowedType(String typeName) {
        if (typeName == null || typeName.isBlank()) return false;
        return ALLOWED_TYPE_PREFIXES.stream().anyMatch(typeName::startsWith);
    }

    private Optional<V> getLocal(K key) {
        Entry<V> entry = this.snapshot.get().get(key);
        if (entry == null) {
            return Optional.empty();
        }
        Instant now = Instant.now();
        if (now.isAfter(entry.expiresAt())) {
            this.snapshot.updateAndGet(current -> {
                Entry<V> latest = current.get(key);
                if (latest == null || !now.isAfter(latest.expiresAt())) {
                    return current;
                }
                Map<K, Entry<V>> next = new LinkedHashMap<>(current);
                next.remove(key);
                return Collections.unmodifiableMap(next);
            });
            return Optional.empty();
        }
        return Optional.of(entry.value());
    }

    private void putLocal(K key, V value) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(this.defaultTtl);
        this.snapshot.updateAndGet(current -> {
            LinkedHashMap<K, Entry<V>> next = new LinkedHashMap<>(current.size() + 1);
            for (Map.Entry<K, Entry<V>> e : current.entrySet()) {
                if (!now.isAfter(e.getValue().expiresAt()) && !e.getKey().equals(key)) {
                    next.put(e.getKey(), e.getValue());
                }
            }
            while (next.size() >= this.maxEntries) {
                var it = next.entrySet().iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                } else {
                    break;
                }
            }
            next.put(key, Entry.<V>builder().value(value).expiresAt(expiresAt).build());
            return Collections.unmodifiableMap(next);
        });
    }

    @Builder
    private record Entry<V>(V value, Instant expiresAt) {
    }

    @Builder
    private record CachedEnvelope(String typeName, String payloadJson) {
    }
}
