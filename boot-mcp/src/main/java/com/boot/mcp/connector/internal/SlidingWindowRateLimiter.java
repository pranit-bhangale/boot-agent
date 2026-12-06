package com.boot.mcp.connector.internal;

import com.boot.mcp.connector.api.ConnectorProperties;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Virtual-thread-friendly sliding window rate limiter keyed by caller + connector.
 * Uses {@link ReentrantLock} per bucket instead of {@code synchronized} to avoid carrier pinning.
 */
@Component
class SlidingWindowRateLimiter {

    private final ConnectorProperties properties;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    SlidingWindowRateLimiter(ConnectorProperties properties) {
        this.properties = properties;
    }

    boolean tryAcquire(String key) {
        Bucket bucket = this.buckets.computeIfAbsent(key, ignored -> new Bucket());
        return bucket.tryAcquire(
                this.properties.rateLimitMaxRequests(),
                this.properties.rateLimitWindow().toMillis()
        );
    }

    private static final class Bucket {
        private final ReentrantLock lock = new ReentrantLock();
        private final Deque<Long> timestamps = new ConcurrentLinkedDeque<>();

        boolean tryAcquire(int maxRequests, long windowMs) {
            long now = Instant.now().toEpochMilli();
            long cutoff = now - windowMs;
            this.lock.lock();
            try {
                while (!this.timestamps.isEmpty() && this.timestamps.peekFirst() < cutoff) {
                    this.timestamps.pollFirst();
                }
                if (this.timestamps.size() >= maxRequests) {
                    return false;
                }
                this.timestamps.addLast(now);
                return true;
            } finally {
                this.lock.unlock();
            }
        }
    }
}
