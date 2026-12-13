package com.boot.mcp.connector.internal;

import com.boot.mcp.connector.api.ConnectorProperties;
import lombok.Builder;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Distributed Redis sliding-window rate limiter keyed by caller + connector across replicas,
 * with explicit in-memory mode for isolated test suites.
 */
@Component
class SlidingWindowRateLimiter {

    private static final String KEY_PREFIX = "boot:mcp:ratelimit:";

    private static final DefaultRedisScript<Long> SLIDING_WINDOW_SCRIPT = new DefaultRedisScript<>("""
            local key = KEYS[1]
            local now = tonumber(ARGV[1])
            local cutoff = tonumber(ARGV[2])
            local maxRequests = tonumber(ARGV[3])
            local ttlMs = tonumber(ARGV[4])
            local member = ARGV[5]
            redis.call('ZREMRANGEBYSCORE', key, '-inf', cutoff)
            local count = redis.call('ZCARD', key)
            if count >= maxRequests then
                return 0
            end
            redis.call('ZADD', key, now, member)
            redis.call('PEXPIRE', key, ttlMs)
            return 1
            """, Long.class);

    private final ConnectorProperties properties;
    private final StringRedisTemplate redisTemplate;
    private final boolean useRedis;
    private final AtomicReference<Map<String, AtomicReference<WindowState>>> buckets =
            new AtomicReference<>(Map.of());

    SlidingWindowRateLimiter(ConnectorProperties properties) {
        this(properties, (StringRedisTemplate) null);
    }

    @Autowired
    SlidingWindowRateLimiter(
            ConnectorProperties properties,
            ObjectProvider<StringRedisTemplate> redisTemplateProvider
    ) {
        this(properties, redisTemplateProvider != null ? redisTemplateProvider.getIfAvailable() : null);
    }

    SlidingWindowRateLimiter(ConnectorProperties properties, StringRedisTemplate redisTemplate) {
        this.properties = properties;
        String store = properties.stateStore() != null ? properties.stateStore().trim() : "redis";
        this.useRedis = !"memory".equalsIgnoreCase(store);
        this.redisTemplate = this.useRedis ? redisTemplate : null;
        if (this.useRedis && this.redisTemplate == null) {
            throw new IllegalStateException(
                    "StringRedisTemplate bean is required when boot.mcp.connectors.state-store=redis");
        }
    }

    boolean tryAcquire(String key) {
        long now = System.currentTimeMillis();
        long windowMs = Math.max(1L, this.properties.rateLimitWindow().toMillis());
        int maxRequests = Math.max(1, this.properties.rateLimitMaxRequests());
        return this.useRedis
                ? tryAcquireRedis(key, now, windowMs, maxRequests)
                : tryAcquireLocal(key, now, windowMs, maxRequests);
    }

    private boolean tryAcquireRedis(String key, long now, long windowMs, int maxRequests) {
        String redisKey = KEY_PREFIX + key;
        long cutoff = now - windowMs;
        String member = "%d:%s".formatted(now, UUID.randomUUID());
        Long result = this.redisTemplate.execute(
                SLIDING_WINDOW_SCRIPT,
                List.of(redisKey),
                Long.toString(now),
                Long.toString(cutoff),
                Integer.toString(maxRequests),
                Long.toString(windowMs),
                member
        );
        return Long.valueOf(1L).equals(result);
    }

    private boolean tryAcquireLocal(String key, long now, long windowMs, int maxRequests) {
        AtomicReference<WindowState> bucketRef = resolveBucket(key, now, windowMs);
        AtomicBoolean allowed = new AtomicBoolean(false);
        bucketRef.updateAndGet(current -> {
            WindowState pruned = current.prune(now - windowMs);
            if (pruned.timestamps().length >= maxRequests) {
                allowed.set(false);
                return pruned;
            }
            allowed.set(true);
            return pruned.append(now);
        });
        return allowed.get();
    }

    private AtomicReference<WindowState> resolveBucket(String key, long now, long windowMs) {
        AtomicReference<WindowState> existing = this.buckets.get().get(key);
        if (existing != null) {
            return existing;
        }
        int maxBuckets = Math.max(1, this.properties.rateLimitMaxBuckets());
        long cutoff = now - windowMs;
        Map<String, AtomicReference<WindowState>> updated = this.buckets.updateAndGet(current -> {
            if (current.containsKey(key)) {
                return current;
            }
            LinkedHashMap<String, AtomicReference<WindowState>> next = new LinkedHashMap<>(current.size() + 1);
            for (Map.Entry<String, AtomicReference<WindowState>> entry : current.entrySet()) {
                if (!entry.getValue().get().isExpired(cutoff)) {
                    next.put(entry.getKey(), entry.getValue());
                }
            }
            while (next.size() >= maxBuckets) {
                var it = next.entrySet().iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                } else {
                    break;
                }
            }
            next.put(key, new AtomicReference<>(WindowState.EMPTY));
            return Collections.unmodifiableMap(next);
        });
        return updated.get(key);
    }

    @Builder
    private record WindowState(long[] timestamps) {
        static final WindowState EMPTY = WindowState.builder().timestamps(new long[0]).build();

        WindowState prune(long cutoff) {
            int start = 0;
            while (start < this.timestamps.length && this.timestamps[start] < cutoff) {
                start++;
            }
            if (start == 0) {
                return this;
            }
            return WindowState.builder()
                    .timestamps(Arrays.copyOfRange(this.timestamps, start, this.timestamps.length))
                    .build();
        }

        WindowState append(long timestamp) {
            long[] next = Arrays.copyOf(this.timestamps, this.timestamps.length + 1);
            next[this.timestamps.length] = timestamp;
            return WindowState.builder().timestamps(next).build();
        }

        boolean isExpired(long cutoff) {
            return this.timestamps.length == 0 || this.timestamps[this.timestamps.length - 1] < cutoff;
        }
    }
}
