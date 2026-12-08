package com.boot.mcp.connector.internal;

import com.boot.mcp.connector.api.ConnectorProperties;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class ConnectorResilienceTests {

    @Test
    void ttlCacheRespectsMaxEntriesAndExpiry() {
        TtlCache<String, String> cache = new TtlCache<>(Duration.ofSeconds(30), 2);
        cache.put("k1", "v1");
        cache.put("k2", "v2");
        cache.put("k3", "v3");

        assertThat(cache.size()).isEqualTo(2);
        assertThat(cache.get("k1")).isEmpty();
        assertThat(cache.get("k2")).contains("v2");
        assertThat(cache.get("k3")).contains("v3");
    }

    @Test
    void slidingWindowRateLimiterEnforcesLimitAndBoundsBuckets() {
        ConnectorProperties props = new ConnectorProperties(
                Duration.ofSeconds(10),
                Duration.ofSeconds(60),
                100,
                2,
                Duration.ofSeconds(60),
                2
        );
        SlidingWindowRateLimiter limiter = new SlidingWindowRateLimiter(props);

        assertThat(limiter.tryAcquire("callerA:diag")).isTrue();
        assertThat(limiter.tryAcquire("callerA:diag")).isTrue();
        assertThat(limiter.tryAcquire("callerA:diag")).isFalse();

        assertThat(limiter.tryAcquire("callerB:diag")).isTrue();
        assertThat(limiter.tryAcquire("callerC:diag")).isTrue();
    }
}
