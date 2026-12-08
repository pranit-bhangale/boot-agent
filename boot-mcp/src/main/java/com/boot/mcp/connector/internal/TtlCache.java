package com.boot.mcp.connector.internal;

import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Bounded, lock-free-read generic TTL cache backed by an immutable {@link AtomicReference} snapshot.
 */
final class TtlCache<K, V> {

    private static final int DEFAULT_MAX_ENTRIES = 500;

    private final AtomicReference<Map<K, Entry<V>>> snapshot = new AtomicReference<>(Map.of());
    private final Duration defaultTtl;
    private final int maxEntries;

    TtlCache(Duration defaultTtl) {
        this(defaultTtl, DEFAULT_MAX_ENTRIES);
    }

    TtlCache(Duration defaultTtl, int maxEntries) {
        this.defaultTtl = defaultTtl;
        this.maxEntries = Math.max(1, maxEntries);
    }

    Optional<V> get(K key) {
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

    void put(K key, V value) {
        if (this.defaultTtl == null || this.defaultTtl.isZero() || this.defaultTtl.isNegative()) {
            return;
        }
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
            next.put(key, new Entry<>(value, expiresAt));
            return Collections.unmodifiableMap(next);
        });
    }

    int size() {
        return this.snapshot.get().size();
    }

    private record Entry<V>(V value, Instant expiresAt) {
    }
}
