package com.boot.agent.chat.internal;

import com.boot.agent.chat.api.ChatProperties;
import com.boot.agent.shared.api.RateLimitExceededException;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Lock-free sliding-window rate limiter protecting the public Chat API against abuse and token-cost DoS.
 * Uses {@link AtomicReference} CAS state transitions with bounded bucket eviction.
 */
@Component
class ChatRateLimiter {

    private final ChatProperties properties;
    private final AtomicReference<Map<String, AtomicReference<WindowState>>> buckets = new AtomicReference<>(Map.of());

    ChatRateLimiter(ChatProperties properties) {
        this.properties = properties;
    }

    void checkAllowed(String clientKey) {
        String key = (clientKey == null || clientKey.isBlank()) ? "anonymous" : clientKey.trim();
        long now = System.currentTimeMillis();
        long windowMs = Math.max(1L, this.properties.rateLimitWindow().toMillis());
        int maxRequests = this.properties.rateLimitMaxRequests();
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
        if (!allowed.get()) throw new RateLimitExceededException("Rate limit exceeded for key=" + key);
    }

    private AtomicReference<WindowState> resolveBucket(String key, long now, long windowMs) {
        AtomicReference<WindowState> existing = this.buckets.get().get(key);
        if (existing != null) return existing;
        int maxBuckets = this.properties.rateLimitMaxBuckets();
        long cutoff = now - windowMs;
        Map<String, AtomicReference<WindowState>> updated = this.buckets.updateAndGet(current -> {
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

    private record WindowState(long[] timestamps) {
        static final WindowState EMPTY = new WindowState(new long[0]);

        WindowState prune(long cutoff) {
            int start = 0;
            while (start < this.timestamps.length && this.timestamps[start] < cutoff) {
                start++;
            }
            if (start == 0) return this;
            return new WindowState(Arrays.copyOfRange(this.timestamps, start, this.timestamps.length));
        }

        WindowState append(long timestamp) {
            long[] next = Arrays.copyOf(this.timestamps, this.timestamps.length + 1);
            next[this.timestamps.length] = timestamp;
            return new WindowState(next);
        }

        boolean isExpired(long cutoff) {
            return this.timestamps.length == 0 || this.timestamps[this.timestamps.length - 1] < cutoff;
        }
    }
}
