package com.boot.agent.hitl.internal;

import com.boot.agent.guardrail.api.GuardrailResult;
import com.boot.agent.guardrail.api.GuardrailService;
import com.boot.agent.guardrail.api.GuardrailViolationException;
import com.boot.agent.guardrail.api.ValidationPhase;
import com.boot.agent.shared.api.AgentJsonSupport;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.model.tool.DefaultToolExecutionResult;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Single-responsibility guardrail interceptor validating tool call arguments before execution
 * and redacting unsafe tool results after execution.
 */
@Slf4j
@Component
class ToolCallGuardrailInterceptor {

    private final GuardrailService guardrailService;

    ToolCallGuardrailInterceptor(GuardrailService guardrailService) {
        this.guardrailService = guardrailService;
    }

    boolean isToolCallSafe(String toolName, String argumentsJson) {
        try {
            this.guardrailService.validateToolCall(toolName, argumentsJson);
            return true;
        } catch (GuardrailViolationException ex) {
            log.warn("[HITL] [GUARDRAIL-DENIED] tool={}, reason={}", toolName, ex.getMessage());
            return false;
        }
    }

    ToolExecutionResult sanitizeToolResults(ToolExecutionResult rawResult) {
        List<Message> history = rawResult.conversationHistory();
        if (history.isEmpty()) {
            return rawResult;
        }
        List<Message> sanitized = new ArrayList<>(history.size());
        boolean changed = false;
        for (Message message : history) {
            if (message instanceof ToolResponseMessage trm) {
                List<ToolResponseMessage.ToolResponse> updated = new ArrayList<>(trm.getResponses().size());
                for (ToolResponseMessage.ToolResponse resp : trm.getResponses()) {
                    GuardrailResult check = this.guardrailService.evaluate(resp.responseData(), ValidationPhase.TOOL_RESULT);
                    if (!check.valid()) {
                        changed = true;
                        log.warn("[HITL] [TOOL-RESULT-REDACTED] tool={}", resp.name());
                        updated.add(new ToolResponseMessage.ToolResponse(
                                resp.id(),
                                resp.name(),
                                AgentJsonSupport.toJson(Map.of(
                                        "status", "REDACTED",
                                        "message", check.firstViolationMessage()
                                ))
                        ));
                    } else {
                        updated.add(resp);
                    }
                }
                sanitized.add(ToolResponseMessage.builder().responses(updated).metadata(trm.getMetadata()).build());
            } else {
                sanitized.add(message);
            }
        }
        if (!changed) {
            return rawResult;
        }
        return DefaultToolExecutionResult.builder()
                .conversationHistory(sanitized)
                .returnDirect(rawResult.returnDirect())
                .build();
    }
}
