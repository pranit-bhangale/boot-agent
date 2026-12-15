package com.boot.agent.hitl.internal;

import com.boot.agent.hitl.api.HitlConversationContext;
import com.boot.agent.hitl.api.ToolApprovalAuditEvent;
import io.micrometer.observation.ObservationRegistry;
import org.jspecify.annotations.NonNull;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.DefaultToolCallingManager;
import org.springframework.ai.model.tool.ToolCallDecision;
import org.springframework.ai.model.tool.ToolCallDecisions;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.execution.ToolExecutionExceptionProcessor;
import org.springframework.ai.tool.resolution.ToolCallbackResolver;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Primary {@link ToolCallingManager} decorator orchestrating argument guardrails on every tool call,
 * human-in-the-loop / risk-based approval decisions, delegated execution, and tool-result sanitization.
 */
@Primary
@Component
class HumanApprovalToolCallingManager implements ToolCallingManager {

    private final DefaultToolCallingManager delegate;
    private final ToolCallGuardrailInterceptor guardrailInterceptor;
    private final ToolApprovalCoordinator approvalCoordinator;
    private final ToolMetadataResolver metadataResolver;
    private final ApplicationEventPublisher events;

    HumanApprovalToolCallingManager(
            ObjectProvider<ObservationRegistry> observationRegistry,
            ObjectProvider<ToolCallbackResolver> toolCallbackResolver,
            ObjectProvider<ToolExecutionExceptionProcessor> exceptionProcessor,
            ToolCallGuardrailInterceptor guardrailInterceptor,
            ToolApprovalCoordinator approvalCoordinator,
            ToolMetadataResolver metadataResolver,
            ApplicationEventPublisher events
    ) {
        DefaultToolCallingManager.Builder builder = DefaultToolCallingManager.builder();
        observationRegistry.ifAvailable(builder::observationRegistry);
        toolCallbackResolver.ifAvailable(builder::toolCallbackResolver);
        exceptionProcessor.ifAvailable(builder::toolExecutionExceptionProcessor);
        this.delegate = builder.build();
        this.guardrailInterceptor = guardrailInterceptor;
        this.approvalCoordinator = approvalCoordinator;
        this.metadataResolver = metadataResolver;
        this.events = events;
    }

    @Override
    public @NonNull List<ToolDefinition> resolveToolDefinitions(@NonNull ToolCallingChatOptions chatOptions) {
        return this.delegate.resolveToolDefinitions(chatOptions);
    }

    @Override
    public @NonNull ToolExecutionResult executeToolCalls(@NonNull Prompt prompt, @NonNull ChatResponse chatResponse) {
        return executeInternal(prompt, chatResponse, null);
    }

    @Override
    public @NonNull ToolExecutionResult executeToolCalls(
            @NonNull Prompt prompt,
            @NonNull ChatResponse chatResponse,
            @NonNull ToolCallDecisions decisions
    ) {
        return executeInternal(prompt, chatResponse, decisions);
    }

    private ToolExecutionResult executeInternal(
            Prompt prompt,
            ChatResponse chatResponse,
            ToolCallDecisions providedDecisions
    ) {
        AssistantMessage assistantMessage = extractAssistantToolMessage(chatResponse);
        if (assistantMessage == null || assistantMessage.getToolCalls().isEmpty()) {
            ToolExecutionResult raw = providedDecisions == null
                    ? this.delegate.executeToolCalls(prompt, chatResponse)
                    : this.delegate.executeToolCalls(prompt, chatResponse, providedDecisions);
            return this.guardrailInterceptor.sanitizeToolResults(raw);
        }
        List<AssistantMessage.ToolCall> toolCalls = assistantMessage.getToolCalls();
        List<String> keys = ToolCallDecisions.toolCallKeys(assistantMessage);
        String conversationId = extractConversationId(prompt);
        List<ToolCallDecision> enforced = new ArrayList<>(toolCalls.size());
        for (int i = 0; i < toolCalls.size(); i++) {
            AssistantMessage.ToolCall call = toolCalls.get(i);
            String key = keys.get(i);
            ToolMetadataResolver.ResolvedToolInfo toolInfo = this.metadataResolver.resolve(prompt, call.name());
            if (!this.guardrailInterceptor.isToolCallSafe(toolInfo.effectiveName(), call.arguments())) {
                this.events.publishEvent(ToolApprovalAuditEvent.of(
                        key, toolInfo.effectiveName(), false, false, "Blocked by tool-call guardrail"));
                enforced.add(ToolCallDecision.deny(key, "Blocked by tool security guardrail policy."));
            } else {
                ToolCallDecision provided = providedDecisions != null ? providedDecisions.decisionOn(key) : null;
                enforced.add(provided != null
                        ? provided
                        : this.approvalCoordinator.decide(call, key, conversationId, toolInfo));
            }
        }
        ToolExecutionResult rawResult = this.delegate.executeToolCalls(prompt, chatResponse, new ToolCallDecisions(enforced));
        return this.guardrailInterceptor.sanitizeToolResults(rawResult);
    }

    private static String extractConversationId(Prompt prompt) {
        if (prompt != null && prompt.getOptions() instanceof ToolCallingChatOptions options) {
            var toolContext = options.getToolContext();
            if (toolContext != null) {
                Object value = toolContext.get(HitlConversationContext.TOOL_CONTEXT_KEY);
                if (value instanceof String s && !s.isBlank()) {
                    return s.trim();
                }
            }
        }
        return null;
    }

    private static AssistantMessage extractAssistantToolMessage(ChatResponse chatResponse) {
        if (chatResponse == null) return null;
        return chatResponse.getResults().stream()
                .map(Generation::getOutput)
                .filter(AssistantMessage::hasToolCalls)
                .findFirst()
                .orElse(null);
    }
}
