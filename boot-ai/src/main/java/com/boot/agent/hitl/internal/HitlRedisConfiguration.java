package com.boot.agent.hitl.internal;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

import java.nio.charset.StandardCharsets;

/**
 * Registers Redis Pub/Sub listener waking up waiting HITL tool approval futures across pods.
 */
@Configuration
@ConditionalOnProperty(prefix = "boot.agent.hitl", name = "web-approval-enabled", havingValue = "true")
class HitlRedisConfiguration {

    @Bean
    @ConditionalOnBean({RedisConnectionFactory.class, WebApprovalPrompter.class})
    @ConditionalOnProperty(prefix = "boot.agent.hitl", name = "redis-pubsub-enabled", havingValue = "true", matchIfMissing = true)
    RedisMessageListenerContainer hitlDecisionListenerContainer(
            RedisConnectionFactory connectionFactory,
            WebApprovalPrompter prompter
    ) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(
                (message, pattern) -> {
                    String toolCallId = new String(message.getBody(), StandardCharsets.UTF_8);
                    prompter.onDecisionSignal(toolCallId);
                },
                new ChannelTopic(WebApprovalPrompter.REDIS_DECISION_CHANNEL)
        );
        return container;
    }
}
