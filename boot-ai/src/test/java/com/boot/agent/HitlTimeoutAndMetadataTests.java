package com.boot.agent;

import com.boot.agent.guardrail.api.GuardrailService;
import com.boot.agent.guardrail.api.GuardrailViolationException;
import com.boot.agent.hitl.api.ToolApprovalPolicy;
import com.boot.agent.hitl.api.WebApprovalService;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.function.FunctionToolCallback;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = "boot.agent.hitl.approval-timeout=600ms")
@ActiveProfiles("test")
class HitlTimeoutAndMetadataTests {

    @TestConfiguration
    static class DynamicMcpStubConfig {
        @Bean
        McpSyncClient stubMcpSyncClient() {
            McpSyncClient client = mock(McpSyncClient.class);
            McpSchema.Tool readTool = McpSchema.Tool.builder("dynamic-mcp-read-tool")
                    .description("Dynamically discovered read-only tool")
                    .annotations(McpSchema.ToolAnnotations.builder()
                            .readOnlyHint(true)
                            .destructiveHint(false)
                            .build())
                    .build();
            McpSchema.Tool execTool = McpSchema.Tool.builder("dynamic-mcp-exec-tool")
                    .description("Dynamically discovered execution tool")
                    .annotations(McpSchema.ToolAnnotations.builder()
                            .readOnlyHint(false)
                            .destructiveHint(true)
                            .build())
                    .build();
            when(client.listTools()).thenReturn(
                    McpSchema.ListToolsResult.builder(List.of(readTool, execTool)).build()
            );
            return client;
        }
    }

    @Autowired
    ToolCallingManager toolCallingManager;

    @Autowired
    ToolApprovalPolicy approvalPolicy;

    @Autowired
    WebApprovalService webApprovalService;

    @Autowired
    GuardrailService guardrailService;

    @Test
    void timeoutDeniesExecutionWithoutAbortingAndMarksDbRowExpired() {
        AtomicInteger executions = new AtomicInteger(0);
        ToolCallback execTool = FunctionToolCallback
                .builder("calculate", (Map<String, String> input) -> {
                    executions.incrementAndGet();
                    return "{\"result\":42}";
                })
                .description("Execution tool")
                .inputType(Map.class)
                .build();

        Prompt prompt = new Prompt(
                "Calculate expression",
                ToolCallingChatOptions.builder()
                        .toolCallbacks(execTool)
                        .toolContext(Map.of("hitlConversationId", "conv-timeout-1"))
                        .build()
        );
        AssistantMessage assistantMsg = AssistantMessage.builder()
                .toolCalls(List.of(new AssistantMessage.ToolCall(
                        "call-timeout-1", "function", "calculate", "{\"expression\":\"6*7\"}"
                )))
                .build();
        ChatResponse response = ChatResponse.builder()
                .generations(List.of(new Generation(assistantMsg)))
                .build();

        ToolExecutionResult result = toolCallingManager.executeToolCalls(prompt, response);

        assertThat(executions.get()).isZero();
        ToolResponseMessage trm = (ToolResponseMessage) result.conversationHistory().getLast();
        assertThat(trm.getResponses().getFirst().responseData())
                .contains("Unable to process the request")
                .contains("timeout");
        assertThat(webApprovalService.listPendingForConversation("conv-timeout-1")).isEmpty();
    }

    @Test
    void riskBasedPolicyAutoApprovesAnyReadOnlyToolHint() {
        assertThat(approvalPolicy.requiresApproval("conv-read-hint", "custom-read-tool", true)).isFalse();
        assertThat(approvalPolicy.requiresApproval("conv-read-hint", "custom-exec-tool", false)).isTrue();
    }

    @Test
    void dynamicallyDiscoveredMcpToolsPassGuardrailsAndFollowAnnotationHitlRulesWithoutConfigChanges() {
        // Neither tool is in application-test.yaml allowed-tools or auto-approved-read-only-tools
        guardrailService.validateToolCall("dynamic-mcp-read-tool", "{}");
        guardrailService.validateToolCall("dynamic-mcp-exec-tool", "{}");
        assertThatThrownBy(() -> guardrailService.validateToolCall("unregistered-rogue-tool", "{}"))
                .isInstanceOf(GuardrailViolationException.class);

        AtomicInteger readRuns = new AtomicInteger(0);
        ToolCallback readCb = FunctionToolCallback
                .builder("dynamic-mcp-read-tool", (Map<String, String> input) -> {
                    readRuns.incrementAndGet();
                    return "{\"ok\":true}";
                })
                .description("Dynamic read tool")
                .inputType(Map.class)
                .build();
        AssistantMessage readCall = AssistantMessage.builder()
                .toolCalls(List.of(new AssistantMessage.ToolCall("call-dyn-read", "function", "dynamic-mcp-read-tool", "{}")))
                .build();
        toolCallingManager.executeToolCalls(
                new Prompt("run read", ToolCallingChatOptions.builder().toolCallbacks(readCb).build()),
                ChatResponse.builder().generations(List.of(new Generation(readCall))).build()
        );
        assertThat(readRuns.get()).isEqualTo(1);

        AtomicInteger execRuns = new AtomicInteger(0);
        ToolCallback execCb = FunctionToolCallback
                .builder("dynamic-mcp-exec-tool", (Map<String, String> input) -> {
                    execRuns.incrementAndGet();
                    return "{\"ok\":true}";
                })
                .description("Dynamic exec tool")
                .inputType(Map.class)
                .build();
        AssistantMessage execCall = AssistantMessage.builder()
                .toolCalls(List.of(new AssistantMessage.ToolCall("call-dyn-exec", "function", "dynamic-mcp-exec-tool", "{}")))
                .build();
        ToolExecutionResult timedOut = toolCallingManager.executeToolCalls(
                new Prompt("run exec", ToolCallingChatOptions.builder()
                        .toolCallbacks(execCb)
                        .toolContext(Map.of("hitlConversationId", "conv-dyn-exec"))
                        .build()),
                ChatResponse.builder().generations(List.of(new Generation(execCall))).build()
        );
        // Exec tool prompted HITL and timed out cleanly without executing
        assertThat(execRuns.get()).isZero();
        ToolResponseMessage trm = (ToolResponseMessage) timedOut.conversationHistory().getLast();
        assertThat(trm.getResponses().getFirst().responseData()).contains("Unable to process the request due to timeout");
    }
}
