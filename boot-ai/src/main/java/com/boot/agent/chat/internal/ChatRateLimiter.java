package com.boot.agent.chat.internal;

import com.boot.agent.chat.api.ChatProperties;
import com.boot.agent.shared.api.RateLimitExceededException;
import lombok.Builder;
import org.springframework.beans.factory.ObjectProvider;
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
 * Distributed Redis sliding-window rate limiter protecting the public Chat API against abuse
 * and token-cost DoS across replicas, with explicit in-memory mode for isolated test suites.
 */
@Component
class ChatRateLimiter {

    private static final String KEY_PREFIX = "boot:ai:ratelimit:";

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

    private final ChatProperties properties;
    private final StringRedisTemplate redisTemplate;
    private final boolean useRedis;
    private final AtomicReference<Map<String, AtomicReference<WindowState>>> localBuckets =
            new AtomicReference<>(Map.of());

    ChatRateLimiter(ChatProperties properties, ObjectProvider<StringRedisTemplate> redisTemplateProvider) {
        this.properties = properties;
        String store = properties.rateLimitStore() != null ? properties.rateLimitStore().trim() : "redis";
        this.useRedis = !"memory".equalsIgnoreCase(store);
        this.redisTemplate = this.useRedis ? redisTemplateProvider.getIfAvailable() : null;
        if (this.useRedis && this.redisTemplate == null) {
            throw new IllegalStateException(
                    "StringRedisTemplate bean is required when boot.agent.chat.rate-limit-store=redis");
        }
    }

    void checkAllowed(String clientKey) {
        String key = (clientKey == null || clientKey.isBlank()) ? "anonymous" : clientKey.trim();
        long now = System.currentTimeMillis();
        long windowMs = Math.max(1L, this.properties.rateLimitWindow().toMillis());
        int maxRequests = Math.max(1, this.properties.rateLimitMaxRequests());
        boolean permitted = this.useRedis
                ? checkRedisAllowed(key, now, windowMs, maxRequests)
                : checkLocalAllowed(key, now, windowMs, maxRequests);
        if (!permitted) {
            throw new RateLimitExceededException("""
                    Rate limit exceeded for key=%s\
                    """.formatted(key));
        }
    }

    private boolean checkRedisAllowed(String key, long now, long windowMs, int maxRequests) {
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

    private boolean checkLocalAllowed(String key, long now, long windowMs, int maxRequests) {
        AtomicReference<WindowState> bucketRef = resolveLocalBucket(key, now, windowMs);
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

    private AtomicReference<WindowState> resolveLocalBucket(String key, long now, long windowMs) {
        AtomicReference<WindowState> existing = this.localBuckets.get().get(key);
        if (existing != null) return existing;
        int maxBuckets = this.properties.rateLimitMaxBuckets();
        long cutoff = now - windowMs;
        Map<String, AtomicReference<WindowState>> updated = this.localBuckets.updateAndGet(current -> {
            if (current.containsKey(key)) return current;
            LinkedHashMap<String, AtomicReference<WindowState>> next = new LinkedHashMap<>(current.size() + 1);
            for (Map.Entry<String, AtomicReference<WindowState>> entry : current.entrySet()) {
                if (!entry.getValue().get().isExpired(cutoff)) next.put(entry.getKey(), entry.getValue());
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
            if (start == 0) return this;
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
