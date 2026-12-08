package com.boot.analytics;

import com.boot.analytics.shared.api.ConversationTraceMessage;
import com.boot.analytics.storage.api.TraceStoragePort;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.concurrent.TimeUnit;

import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;

@SpringBootTest(properties = {
        "boot.analytics.kafka.enabled=true",
        "spring.kafka.producer.key-serializer=org.apache.kafka.common.serialization.StringSerializer",
        "spring.kafka.producer.value-serializer=org.apache.kafka.common.serialization.StringSerializer"
})
@EmbeddedKafka(partitions = 1, topics = "boot.agent.conversation.traces")
@ActiveProfiles("test")
class KafkaIngestionIntegrationTests {

    @Autowired
    KafkaTemplate<String, String> kafkaTemplate;

    @MockitoBean
    TraceStoragePort storage;

    @Test
    void consumesConversationTraceJsonAndPersistsToStorage() throws Exception {
        String payload = """
                {
                  "schemaVersion": "1.0",
                  "eventId": "evt-1",
                  "traceId": "trace-abc-123",
                  "conversationId": "conv-xyz-1",
                  "turnSequence": 1,
                  "channel": "REST",
                  "timestamp": "2026-12-08T15:40:00Z",
                  "endTime": "2026-12-08T15:40:01Z",
                  "durationMs": 420,
                  "userPrompt": "Run diagnostics",
                  "finalResponse": "All systems operational",
                  "finalStatus": "COMPLETED",
                  "blockedByGuardrail": false,
                  "abortedByHuman": false,
                  "tokenSummary": {
                    "model": "mock-llm",
                    "llmCalls": 1,
                    "promptTokens": 12,
                    "completionTokens": 8,
                    "totalTokens": 20,
                    "cacheReadTokens": 0
                  },
                  "guardrailSummary": {
                    "blocked": false,
                    "checksCount": 2
                  },
                  "hitlSummary": {
                    "mode": "RISK_BASED",
                    "approvedCount": 1,
                    "deniedCount": 0,
                    "abortedCount": 0
                  },
                  "toolsCalled": ["system-diagnostics"],
                  "spans": [
                    {
                      "spanId": "span-root",
                      "parentSpanId": null,
                      "spanType": "CHAT_TURN",
                      "name": "chat-turn",
                      "status": "COMPLETED",
                      "durationMs": 420,
                      "attributes": {"channel": "REST"}
                    }
                  ]
                }
                """;

        kafkaTemplate.send("boot.agent.conversation.traces", "conv-xyz-1", payload).get(5, TimeUnit.SECONDS);

        await().atMost(10, TimeUnit.SECONDS).untilAsserted(() ->
                verify(storage).saveTrace(argThat((ConversationTraceMessage msg) ->
                        "trace-abc-123".equals(msg.traceId())
                                && "conv-xyz-1".equals(msg.conversationId())
                                && msg.tokenSummary() != null
                                && msg.tokenSummary().totalTokens() == 20
                                && msg.toolsCalled().contains("system-diagnostics")
                                && msg.spans().size() == 1)));
    }
}
