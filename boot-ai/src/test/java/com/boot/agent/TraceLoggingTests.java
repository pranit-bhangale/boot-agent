package com.boot.agent;

import com.boot.agent.chat.api.AgentChatService;
import com.boot.agent.hitl.api.ApprovalDecision;
import com.boot.agent.hitl.api.ApprovalPrompter;
import com.boot.agent.hitl.api.ToolApprovalPolicy;
import com.boot.agent.logging.api.LoggingProperties;
import com.boot.agent.logging.api.SpanType;
import com.boot.agent.logging.api.Trace;
import com.boot.agent.logging.api.TraceCompletedEvent;
import com.boot.agent.shared.api.AgentTurnResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.function.FunctionToolCallback;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.context.event.EventListener;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest(properties = "spring.ai.chat.client.tool-search-advisor.enabled=false")
@ActiveProfiles("test")
class TraceLoggingTests {

    @Autowired
    AgentChatService chatService;
    @Autowired
    LoggingProperties loggingProperties;
    @Autowired
    ToolApprovalPolicy approvalPolicy;

    @BeforeEach
    void reset() {
        TraceMockConfig.CALL_COUNT.set(0);
        TraceMockConfig.CAPTURED_EVENTS.clear();
        approvalPolicy.resetSessionAllowlist();
    }

    @Test
    void capturesFullParentChildTraceAndWritesMultiJsonFilesPerConversation() throws Exception {
        String convId = chatService.createConversation();

        AgentTurnResult turn1 = chatService.ask("Run echo-tool for hello", convId);
        assertThat(turn1.blockedByGuardrail()).isFalse();
        assertThat(turn1.content()).contains("Diagnostics complete");

        AgentTurnResult turn2 = chatService.ask("Run echo-tool again", convId);
        assertThat(turn2.content()).contains("Diagnostics complete");

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            assertThat(TraceMockConfig.CAPTURED_EVENTS).hasSize(2);
            Path convDir = Path.of(loggingProperties.storageDir(), convId);
            assertThat(Files.isDirectory(convDir)).isTrue();
            try (Stream<Path> files = Files.list(convDir)) {
                List<Path> jsonFiles = files.filter(p -> p.toString().endsWith(".json")).toList();
                assertThat(jsonFiles).hasSize(2);
            }
        });

        Trace trace1 = TraceMockConfig.CAPTURED_EVENTS.getFirst().trace();
        assertThat(trace1.conversationId()).isEqualTo(convId);
        assertThat(trace1.turnSequence()).isEqualTo(1);
        assertThat(trace1.toolsCalled()).containsExactly("echo-tool");
        assertThat(trace1.tokenSummary().model()).isEqualTo("mock-llm-v1");
        assertThat(trace1.tokenSummary().llmCalls()).isEqualTo(2);
        assertThat(trace1.tokenSummary().promptTokens()).isEqualTo(35);
        assertThat(trace1.tokenSummary().completionTokens()).isEqualTo(17);
        assertThat(trace1.tokenSummary().totalTokens()).isEqualTo(52);
        assertThat(trace1.hitlSummary().approvedCount()).isEqualTo(1);
        assertThat(trace1.guardrailSummary().checksCount()).isGreaterThanOrEqualTo(4);

        assertThat(trace1.spans())
                .anyMatch(s -> s.spanType() == SpanType.CHAT_TURN && s.parentSpanId() == null)
                .anyMatch(s -> s.spanType() == SpanType.GUARDRAIL_CHECK && s.parentSpanId() != null)
                .anyMatch(s -> s.spanType() == SpanType.LLM_CALL && s.parentSpanId() != null)
                .anyMatch(s -> s.spanType() == SpanType.TOOL_EXECUTION && s.parentSpanId() != null)
                .anyMatch(s -> s.spanType() == SpanType.HITL_DECISION && s.parentSpanId() != null);

        Path convDir = Path.of(loggingProperties.storageDir(), convId);
        List<Path> files;
        try (Stream<Path> s = Files.list(convDir)) {
            files = s.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        }
        Trace persisted = JsonMapper.shared().readValue(Files.readString(files.getFirst()), Trace.class);
        assertThat(persisted.traceId()).isEqualTo(trace1.traceId());
        assertThat(persisted.tokenSummary().totalTokens()).isEqualTo(52);
    }

    @TestConfiguration
    static class TraceMockConfig {
        static final AtomicInteger CALL_COUNT = new AtomicInteger(0);
        static final CopyOnWriteArrayList<TraceCompletedEvent> CAPTURED_EVENTS =
                new CopyOnWriteArrayList<>();

        @Bean
        @Primary
        ChatModel mockChatModel() {
            return new ChatModel() {
                @Override
                public ChatResponse call(Prompt prompt) {
                    int call = CALL_COUNT.incrementAndGet();
                    if (call % 2 == 1) {
                        AssistantMessage toolCallMsg = AssistantMessage.builder()
                                .toolCalls(List.of(new AssistantMessage.ToolCall(
                                        "tc-" + call, "function", "echo-tool", "{\"msg\":\"hello\"}")))
                                .build();
                        ChatResponseMetadata meta = ChatResponseMetadata.builder()
                                .id("resp-" + call)
                                .model("mock-llm-v1")
                                .usage(new DefaultUsage(10, 5, 15))
                                .build();
                        return ChatResponse.builder()
                                .generations(List.of(new Generation(toolCallMsg)))
                                .metadata(meta)
                                .build();
                    }
                    AssistantMessage finalMsg = new AssistantMessage("Diagnostics complete for hello.");
                    ChatResponseMetadata meta = ChatResponseMetadata.builder()
                            .id("resp-" + call)
                            .model("mock-llm-v1")
                            .usage(new DefaultUsage(25, 12, 37))
                            .build();
                    return ChatResponse.builder()
                            .generations(List.of(new Generation(finalMsg)))
                            .metadata(meta)
                            .build();
                }

                @Override
                public ChatOptions getOptions() {
                    return ToolCallingChatOptions.builder().build();
                }
            };
        }

        @Bean
        ToolCallbackProvider echoToolProvider() {
            ToolCallback echoTool = FunctionToolCallback
                    .builder("echo-tool", (Map<String, String> input) ->
                            "{\"echo\":\"" + input.getOrDefault("msg", "") + "\"}")
                    .description("Echoes input safely")
                    .inputType(Map.class)
                    .build();
            return () -> new ToolCallback[]{echoTool};
        }

        @Bean
        @Primary
        ApprovalPrompter traceApprovalPrompter() {
            return req -> CompletableFuture.completedFuture(ApprovalDecision.allowOnce());
        }

        @EventListener
        void onTraceCompleted(TraceCompletedEvent event) {
            CAPTURED_EVENTS.add(event);
        }
    }
}
