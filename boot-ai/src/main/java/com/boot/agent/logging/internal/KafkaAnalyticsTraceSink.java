package com.boot.agent.logging.internal;

import com.boot.agent.logging.api.LoggingProperties;
import com.boot.agent.logging.api.Trace;
import com.boot.agent.logging.api.TraceSink;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Strategy {@link TraceSink} publishing completed {@link Trace} JSON events
 * to Kafka (keyed by {@code conversationId}) for downstream ClickHouse ingestion by {@code boot-analytics}.
 */
@Slf4j
@Order(10)
@Component
@ConditionalOnProperty(prefix = "boot.agent.logging", name = "kafka-enabled", havingValue = "true", matchIfMissing = true)
class KafkaAnalyticsTraceSink implements TraceSink {

    private static final JsonMapper MAPPER = JsonMapper.shared();

    private final ObjectProvider<KafkaTemplate<String, String>> kafkaTemplateProvider;
    private final LoggingProperties properties;

    KafkaAnalyticsTraceSink(
            ObjectProvider<KafkaTemplate<String, String>> kafkaTemplateProvider,
            LoggingProperties properties
    ) {
        this.kafkaTemplateProvider = kafkaTemplateProvider;
        this.properties = properties;
    }

    @Override
    public void write(Trace trace) {
        if (!this.properties.enabled() || !this.properties.kafkaEnabled() || trace == null) return;
        KafkaTemplate<String, String> template = this.kafkaTemplateProvider.getIfAvailable();
        if (template == null) {
            log.debug("[TRACE-KAFKA] KafkaTemplate unavailable; skipping publish for traceId={}", trace.traceId());
            return;
        }
        try {
            String payload = MAPPER.writeValueAsString(trace);
            template.send(this.properties.kafkaTopic(), trace.conversationId(), payload)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.warn("[TRACE-KAFKA] [PUBLISH-FAILED] topic={}, traceId={}, error={}",
                                    this.properties.kafkaTopic(), trace.traceId(), ex.getMessage());
                        } else {
                            log.debug("[TRACE-KAFKA] [PUBLISHED] topic={}, partition={}, traceId={}",
                                    this.properties.kafkaTopic(), result.getRecordMetadata().partition(), trace.traceId());
                        }
                    });
        } catch (Exception ex) {
            log.warn("[TRACE-KAFKA] [SERIALIZE-OR-SEND-ERROR] traceId={}, error={}", trace.traceId(), ex.getMessage());
        }
    }
}
