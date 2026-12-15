package com.boot.mcp.connector.internal;

import com.boot.mcp.connector.api.ConnectorProperties;
import com.boot.mcp.shared.api.CalculationSupport.CalculationResult;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
                Duration.ofSeconds(60),
                100,
                2,
                Duration.ofSeconds(60),
                2
        );
        SlidingWindowRateLimiter limiter = new SlidingWindowRateLimiter(props);

        assertThat(limiter.tryAcquire("callerA:weather")).isTrue();
        assertThat(limiter.tryAcquire("callerA:weather")).isTrue();
        assertThat(limiter.tryAcquire("callerA:weather")).isFalse();

        assertThat(limiter.tryAcquire("callerB:weather")).isTrue();
        assertThat(limiter.tryAcquire("callerC:weather")).isTrue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void redisBackedRateLimiterAndCacheDelegateToRedisAtomically() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ConnectorProperties props = new ConnectorProperties(
                Duration.ofSeconds(45), 100, 3, Duration.ofSeconds(60), 100, "redis"
        );
        when(redis.execute(any(RedisScript.class), eq(List.of("boot:mcp:ratelimit:boot-ai:calc")),
                any(), any(), eq("3"), eq("60000"), any()))
                .thenReturn(1L, 0L);

        SlidingWindowRateLimiter redisLimiter = new SlidingWindowRateLimiter(props, redis);
        assertThat(redisLimiter.tryAcquire("boot-ai:calc")).isTrue();
        assertThat(redisLimiter.tryAcquire("boot-ai:calc")).isFalse();

        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        TtlCache<String, CalculationResult> redisCache = new TtlCache<>(Duration.ofSeconds(45), 100, redis);
        CalculationResult result = CalculationResult.builder()
                .expression("2 + 3 * 4")
                .result(14.0)
                .formattedResult("14")
                .precision(4)
                .computedAt(Instant.parse("2026-12-15T18:00:00Z"))
                .build();

        Map<String, String> stored = new java.util.HashMap<>();
        org.mockito.Mockito.doAnswer(inv -> {
            stored.put(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(ops).set(any(), any(), eq(Duration.ofSeconds(45)));
        when(ops.get("boot:mcp:cache:calc:default:sum")).thenAnswer(inv -> stored.get("boot:mcp:cache:calc:default:sum"));

        redisCache.put("calc:default:sum", result);
        verify(ops).set(eq("boot:mcp:cache:calc:default:sum"), any(), eq(Duration.ofSeconds(45)));
        assertThat(redisCache.get("calc:default:sum")).contains(result);
    }
}
