package com.boot.agent.hitl.internal;

import com.boot.agent.hitl.api.ApprovalDecision;
import com.boot.agent.hitl.api.ApprovalPrompter;
import com.boot.agent.hitl.api.HitlConversationContext;
import com.boot.agent.hitl.api.HitlProperties;
import com.boot.agent.hitl.api.HumanApprovalAbortException;
import com.boot.agent.hitl.api.ToolApprovalAuditEvent;
import com.boot.agent.hitl.api.ToolApprovalPolicy;
import com.boot.agent.hitl.api.ToolCallApprovalRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.model.tool.ToolCallDecision;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Single-responsibility coordinator evaluating {@link ToolApprovalPolicy}, prompting the human operator
 * with bounded timeouts (fail-closed), updating session allowlists, and emitting audit events.
 */
@Slf4j
@Component
class ToolApprovalCoordinator {

    private final ToolApprovalPolicy approvalPolicy;
    private final ObjectProvider<ApprovalPrompter> prompterProvider;
    private final HitlProperties hitlProperties;
    private final ApplicationEventPublisher events;

    ToolApprovalCoordinator(
            ToolApprovalPolicy approvalPolicy,
            ObjectProvider<ApprovalPrompter> prompterProvider,
            HitlProperties hitlProperties,
            ApplicationEventPublisher events
    ) {
        this.approvalPolicy = approvalPolicy;
        this.prompterProvider = prompterProvider;
        this.hitlProperties = hitlProperties;
        this.events = events;
    }

    ToolCallDecision decide(AssistantMessage.ToolCall call, String key) {
        return decide(call, key, null);
    }

    ToolCallDecision decide(AssistantMessage.ToolCall call, String key, String explicitConversationId) {
        String conversationId = (explicitConversationId != null && !explicitConversationId.isBlank())
                ? explicitConversationId.trim()
                : HitlConversationContext.current();
        boolean readOnlyHint = this.hitlProperties.autoApprovedReadOnlyTools().contains(call.name());
        if (!this.approvalPolicy.requiresApproval(conversationId, call.name(), readOnlyHint)) {
            this.events.publishEvent(ToolApprovalAuditEvent.of(
                    key, call.name(), true, false, "Auto-approved by policy"));
            return ToolCallDecision.allow(key);
        }

        ApprovalPrompter prompter = this.prompterProvider.getIfAvailable();
        if (prompter == null) {
            log.warn("[HITL] [FAIL-CLOSED] No ApprovalPrompter available; denying tool={}", call.name());
            this.events.publishEvent(ToolApprovalAuditEvent.of(
                    key, call.name(), false, false, "No ApprovalPrompter registered (fail-closed)"));
            return ToolCallDecision.deny(key, "Tool execution denied: no interactive human approval handler active.");
        }
        String effectiveCallId = (key != null && !key.isBlank()) ? key : "hitl-" + UUID.randomUUID();
        Instant now = Instant.now();
        ToolCallApprovalRequest req = ToolCallApprovalRequest.builder()
                .toolCallId(effectiveCallId)
                .conversationId(conversationId)
                .toolName(call.name())
                .argumentsJson(call.arguments())
                .riskTier(readOnlyHint ? "READ_ONLY" : "EXECUTION")
                .source(call.name().startsWith("boot_mcp") ? "boot-mcp" : "mcp-or-local")
                .createdAt(now)
                .expiresAt(now.plus(this.hitlProperties.approvalTimeout()))
                .build();
        ApprovalDecision decision = awaitHumanDecision(prompter, req);
        this.events.publishEvent(ToolApprovalAuditEvent.of(
                effectiveCallId, call.name(), decision.approved(), decision.allowForSession(), decision.reason()));
        if (decision.abortTurn()) throw new HumanApprovalAbortException(decision.reason());
        if (!decision.approved()) return ToolCallDecision.deny(key, decision.reason());
        if (decision.allowForSession()) this.approvalPolicy.allowForSession(conversationId, call.name());
        return ToolCallDecision.allow(key);
    }

    private ApprovalDecision awaitHumanDecision(ApprovalPrompter prompter, ToolCallApprovalRequest request) {
        long timeoutMs = Math.max(500L, this.hitlProperties.approvalTimeout().toMillis());
        try {
            ApprovalDecision decision = prompter.promptAsync(request)
                    .orTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .join();
            return decision != null ? decision : ApprovalDecision.deny("Empty approval decision (fail-closed).");
        } catch (Exception ex) {
            log.warn("[HITL] [TIMEOUT-OR-ERROR] tool={}, error={}", request.toolName(), ex.getMessage());
            return ApprovalDecision.deny("Human approval timed out or failed (fail-closed deny).");
        }
    }
}
