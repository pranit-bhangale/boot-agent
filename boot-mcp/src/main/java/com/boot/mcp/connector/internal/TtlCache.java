package com.boot.mcp.connector.internal;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight generic TTL cache for connector and resource responses.
 */
final class TtlCache<K, V> {

    private final ConcurrentHashMap<K, Entry<V>> store = new ConcurrentHashMap<>();
    private final Duration defaultTtl;

    TtlCache(Duration defaultTtl) {
        this.defaultTtl = defaultTtl;
    }

    Optional<V> get(K key) {
        Entry<V> entry = this.store.get(key);
        if (entry == null) return Optional.empty();
        if (Instant.now().isAfter(entry.expiresAt())) {
            this.store.remove(key, entry);
            return Optional.empty();
        }
        return Optional.of(entry.value());
    }

    void put(K key, V value) {
        if (this.defaultTtl.isZero() || this.defaultTtl.isNegative()) return;
        this.store.put(key, new Entry<>(value, Instant.now().plus(this.defaultTtl)));
    }

    private record Entry<V>(V value, Instant expiresAt) {
    }
}
