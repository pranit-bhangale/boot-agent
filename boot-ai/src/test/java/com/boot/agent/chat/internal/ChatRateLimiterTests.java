package com.boot.agent.chat.internal;

import com.boot.agent.chat.api.ChatProperties;
import com.boot.agent.shared.api.RateLimitExceededException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ChatRateLimiterTests {

    @Test
    @SuppressWarnings("unchecked")
    void enforcesSlidingWindowViaRedisScript() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(redis);
        when(redis.execute(
                any(RedisScript.class),
                eq(List.of("boot:ai:ratelimit:203.0.113.10")),
                any(), any(), eq("2"), eq("60000"), any()))
                .thenReturn(1L, 1L, 0L);

        ChatProperties props = new ChatProperties(
                1000, Duration.ofMinutes(30), 2, Duration.ofSeconds(60), 5000, "redis"
        );
        ChatRateLimiter limiter = new ChatRateLimiter(props, provider);

        assertThatCode(() -> limiter.checkAllowed("203.0.113.10")).doesNotThrowAnyException();
        assertThatCode(() -> limiter.checkAllowed("203.0.113.10")).doesNotThrowAnyException();
        assertThatThrownBy(() -> limiter.checkAllowed("203.0.113.10"))
                .isInstanceOf(RateLimitExceededException.class);
    }
}
