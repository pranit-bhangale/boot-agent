package com.boot.mcp.connector.internal;

import com.boot.mcp.connector.api.ConnectorProperties;
import com.boot.mcp.connector.api.DiagnosticContracts.DiagnosticReport;
import com.boot.mcp.connector.api.DiagnosticContracts.ProbeItem;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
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

        assertThat(limiter.tryAcquire("callerA:diag")).isTrue();
        assertThat(limiter.tryAcquire("callerA:diag")).isTrue();
        assertThat(limiter.tryAcquire("callerA:diag")).isFalse();

        assertThat(limiter.tryAcquire("callerB:diag")).isTrue();
        assertThat(limiter.tryAcquire("callerC:diag")).isTrue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void redisBackedRateLimiterAndCacheDelegateToRedisAtomically() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ConnectorProperties props = new ConnectorProperties(
                Duration.ofSeconds(45), 100, 3, Duration.ofSeconds(60), 100, "redis"
        );
        when(redis.execute(any(RedisScript.class), eq(List.of("boot:mcp:ratelimit:boot-ai:diag")),
                any(), any(), eq("3"), eq("60000"), any()))
                .thenReturn(1L, 0L);

        SlidingWindowRateLimiter redisLimiter = new SlidingWindowRateLimiter(props, redis);
        assertThat(redisLimiter.tryAcquire("boot-ai:diag")).isTrue();
        assertThat(redisLimiter.tryAcquire("boot-ai:diag")).isFalse();

        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        TtlCache<String, DiagnosticReport> redisCache = new TtlCache<>(Duration.ofSeconds(45), 100, redis);
        DiagnosticReport report = DiagnosticReport.builder()
                .scope("all")
                .callerSubject("boot-ai")
                .runtimeThreadType("virtual-thread")
                .probes(List.of(ProbeItem.builder()
                        .probeName("jvm")
                        .status("OK")
                        .details(Map.of("threads", 8))
                        .durationMs(5)
                        .build()))
                .build();

        Map<String, String> stored = new java.util.HashMap<>();
        org.mockito.Mockito.doAnswer(inv -> {
            stored.put(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(ops).set(any(), any(), eq(Duration.ofSeconds(45)));
        when(ops.get("boot:mcp:cache:diag:default:all")).thenAnswer(inv -> stored.get("boot:mcp:cache:diag:default:all"));

        redisCache.put("diag:default:all", report);
        verify(ops).set(eq("boot:mcp:cache:diag:default:all"), any(), eq(Duration.ofSeconds(45)));
        assertThat(redisCache.get("diag:default:all")).contains(report);
    }
}
