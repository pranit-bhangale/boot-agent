package com.boot.analytics.ingestion.internal;

import com.boot.analytics.shared.api.ConversationTraceMessage;
import com.boot.analytics.shared.api.TraceIngestedEvent;
import com.boot.analytics.storage.api.TraceStoragePort;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.Set;

/**
 * Kafka consumer ingesting {@link ConversationTraceMessage} events from {@code boot-ai}
 * and persisting them into ClickHouse via {@link TraceStoragePort}.
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "boot.analytics.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
class KafkaTraceConsumer {

    private static final JsonMapper MAPPER = JsonMapper.shared();

    private final TraceStoragePort storage;
    private final Validator validator;
    private final ApplicationEventPublisher events;

    KafkaTraceConsumer(TraceStoragePort storage, Validator validator, ApplicationEventPublisher events) {
        this.storage = storage;
        this.validator = validator;
        this.events = events;
    }

    @KafkaListener(
            topics = "${boot.analytics.kafka.topic:boot.agent.conversation.traces}",
            groupId = "${spring.kafka.consumer.group-id:boot-analytics-group}"
    )
    void onTraceMessage(String payload) {
        if (payload == null || payload.isBlank()) return;
        ConversationTraceMessage trace;
        try {
            trace = MAPPER.readValue(payload, ConversationTraceMessage.class);
        } catch (Exception ex) {
            log.warn("[INGESTION] [INVALID-JSON] Ignoring malformed trace message: {}", ex.getMessage());
            this.events.publishEvent(TraceIngestedEvent.failed("unknown", "unknown", "Malformed JSON"));
            return;
        }
        Set<ConstraintViolation<ConversationTraceMessage>> violations = this.validator.validate(trace);
        if (!violations.isEmpty()) {
            log.warn("[INGESTION] [VALIDATION-FAILED] traceId={}, violations={}", trace.traceId(), violations.size());
            this.events.publishEvent(TraceIngestedEvent.failed(trace.traceId(), trace.conversationId(), "Validation failed"));
            return;
        }
        try {
            this.storage.saveTrace(trace);
            int totalTokens = trace.tokenSummary() != null ? trace.tokenSummary().totalTokens() : 0;
            this.events.publishEvent(TraceIngestedEvent.ok(trace.traceId(), trace.conversationId(), trace.spans().size(), totalTokens));
        } catch (Exception ex) {
            log.error("[INGESTION] [STORAGE-ERROR] traceId={}, error={}", trace.traceId(), ex.getMessage());
            this.events.publishEvent(TraceIngestedEvent.failed(trace.traceId(), trace.conversationId(), ex.getClass().getSimpleName()));
            throw ex;
        }
    }
}
