package com.boot.agent.hitl.internal;

import com.boot.agent.hitl.api.ToolApprovalAuditEvent;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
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
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Decorator {@link ToolCallingManager} orchestrating argument guardrails, human-in-the-loop
 * approval decisions, delegated execution, and tool-result sanitization.
 */
@Component
class HumanApprovalToolCallingManager implements ToolCallingManager {

    private final DefaultToolCallingManager delegate;
    private final ToolCallGuardrailInterceptor guardrailInterceptor;
    private final ToolApprovalCoordinator approvalCoordinator;
    private final ApplicationEventPublisher events;

    HumanApprovalToolCallingManager(
            ObjectProvider<ObservationRegistry> observationRegistry,
            ObjectProvider<ToolCallbackResolver> toolCallbackResolver,
            ObjectProvider<ToolExecutionExceptionProcessor> exceptionProcessor,
            ToolCallGuardrailInterceptor guardrailInterceptor,
            ToolApprovalCoordinator approvalCoordinator,
            ApplicationEventPublisher events
    ) {
        DefaultToolCallingManager.Builder builder = DefaultToolCallingManager.builder();
        observationRegistry.ifAvailable(builder::observationRegistry);
        toolCallbackResolver.ifAvailable(builder::toolCallbackResolver);
        exceptionProcessor.ifAvailable(builder::toolExecutionExceptionProcessor);
        this.delegate = builder.build();
        this.guardrailInterceptor = guardrailInterceptor;
        this.approvalCoordinator = approvalCoordinator;
        this.events = events;
    }

    @Override
    public List<ToolDefinition> resolveToolDefinitions(ToolCallingChatOptions chatOptions) {
        return this.delegate.resolveToolDefinitions(chatOptions);
    }

    @Override
    public ToolExecutionResult executeToolCalls(Prompt prompt, ChatResponse chatResponse) {
        AssistantMessage assistantMessage = extractAssistantToolMessage(chatResponse);
        if (assistantMessage == null || assistantMessage.getToolCalls().isEmpty()) {
            return this.delegate.executeToolCalls(prompt, chatResponse);
        }

        List<AssistantMessage.ToolCall> toolCalls = assistantMessage.getToolCalls();
        List<String> keys = ToolCallDecisions.toolCallKeys(assistantMessage);
        List<ToolCallDecision> decisions = new ArrayList<>(toolCalls.size());

        for (int i = 0; i < toolCalls.size(); i++) {
            AssistantMessage.ToolCall call = toolCalls.get(i);
            String key = keys.get(i);
            if (!this.guardrailInterceptor.isToolCallSafe(call.name(), call.arguments())) {
                this.events.publishEvent(ToolApprovalAuditEvent.of(
                        key, call.name(), false, false, "Blocked by tool-call guardrail"));
                decisions.add(ToolCallDecision.deny(key, "Blocked by tool security guardrail policy."));
            } else {
                decisions.add(this.approvalCoordinator.decide(call, key));
            }
        }

        ToolExecutionResult rawResult = this.delegate.executeToolCalls(
                prompt, chatResponse, new ToolCallDecisions(decisions)
        );
        return this.guardrailInterceptor.sanitizeToolResults(rawResult);
    }

    @Override
    public ToolExecutionResult executeToolCalls(Prompt prompt, ChatResponse chatResponse, ToolCallDecisions decisions) {
        return this.guardrailInterceptor.sanitizeToolResults(
                this.delegate.executeToolCalls(prompt, chatResponse, decisions)
        );
    }

    private static AssistantMessage extractAssistantToolMessage(ChatResponse chatResponse) {
        if (chatResponse == null) return null;
        return chatResponse.getResults().stream()
                .map(g -> g.getOutput())
                .filter(AssistantMessage::hasToolCalls)
                .findFirst()
                .orElse(null);
    }
}
