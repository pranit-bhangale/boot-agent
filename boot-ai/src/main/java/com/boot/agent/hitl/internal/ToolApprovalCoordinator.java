package com.boot.agent.hitl.internal;

import com.boot.agent.hitl.api.ApprovalDecision;
import com.boot.agent.hitl.api.ApprovalPrompter;
import com.boot.agent.hitl.api.HitlApprovalResolvedEvent;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Single-responsibility coordinator evaluating {@link ToolApprovalPolicy}, prompting the human operator
 * with bounded timeouts (fail-closed without aborting the turn), updating session allowlists, and emitting audit events.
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
        return decide(call, key, null, null);
    }

    ToolCallDecision decide(AssistantMessage.ToolCall call, String key, String explicitConversationId) {
        return decide(call, key, explicitConversationId, null);
    }

    ToolCallDecision decide(
            AssistantMessage.ToolCall call,
            String key,
            String explicitConversationId,
            ToolMetadataResolver.ResolvedToolInfo resolvedInfo
    ) {
        String conversationId = (explicitConversationId != null && !explicitConversationId.isBlank())
                ? explicitConversationId.trim()
                : HitlConversationContext.current();
        String toolName = (resolvedInfo != null && resolvedInfo.effectiveName() != null && !resolvedInfo.effectiveName().isBlank())
                ? resolvedInfo.effectiveName()
                : call.name();
        boolean readOnlyHint = resolvedInfo != null
                ? resolvedInfo.readOnlyHint()
                : this.hitlProperties.autoApprovedReadOnlyTools().contains(toolName);
        String source = resolvedInfo != null
                ? resolvedInfo.source()
                : (toolName.startsWith("boot_mcp") ? "boot-mcp" : "mcp-or-local");

        if (!this.approvalPolicy.requiresApproval(conversationId, toolName, readOnlyHint)) {
            this.events.publishEvent(ToolApprovalAuditEvent.of(
                    key, toolName, true, false, "Auto-approved by policy"));
            return ToolCallDecision.allow(key);
        }

        ApprovalPrompter prompter = this.prompterProvider.getIfAvailable();
        if (prompter == null) {
            log.warn("[HITL] [FAIL-CLOSED] No ApprovalPrompter available; denying tool={}", toolName);
            this.events.publishEvent(ToolApprovalAuditEvent.of(
                    key, toolName, false, false, "No ApprovalPrompter registered (fail-closed)"));
            return ToolCallDecision.deny(key, "Tool execution denied: no interactive human approval handler active.");
        }
        String effectiveCallId = buildApprovalRequestId(key);
        Instant now = Instant.now();
        ToolCallApprovalRequest req = ToolCallApprovalRequest.builder()
                .toolCallId(effectiveCallId)
                .conversationId(conversationId)
                .toolName(toolName)
                .argumentsJson(call.arguments())
                .riskTier(readOnlyHint ? "READ_ONLY" : "EXECUTION")
                .source(source)
                .promptMessage("Do you want to execute the tool '%s'?".formatted(toolName))
                .createdAt(now)
                .expiresAt(now.plus(this.hitlProperties.approvalTimeout()))
                .build();
        ApprovalOutcome outcome = awaitHumanDecision(prompter, req);
        ApprovalDecision decision = outcome.decision();
        this.events.publishEvent(ToolApprovalAuditEvent.of(
                effectiveCallId, toolName, decision.approved(), decision.allowForSession(), decision.reason()));
        this.events.publishEvent(new HitlApprovalResolvedEvent(
                conversationId,
                effectiveCallId,
                toolName,
                decision.approved(),
                outcome.timedOut(),
                decision.abortTurn(),
                decision.reason()
        ));
        if (decision.abortTurn()) throw new HumanApprovalAbortException(decision.reason());
        if (!decision.approved()) return ToolCallDecision.deny(key, decision.reason());
        if (decision.allowForSession()) this.approvalPolicy.allowForSession(conversationId, toolName);
        return ToolCallDecision.allow(key);
    }

    private ApprovalOutcome awaitHumanDecision(ApprovalPrompter prompter, ToolCallApprovalRequest request) {
        long timeoutMs = Math.max(500L, this.hitlProperties.approvalTimeout().toMillis());
        long timeoutSeconds = Math.max(1L, Math.round(timeoutMs / 1000.0));
        CompletableFuture<ApprovalDecision> future = prompter.promptAsync(request);
        try {
            ApprovalDecision decision = future
                    .orTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .join();
            ApprovalDecision resolved = decision != null
                    ? decision
                    : ApprovalDecision.deny("Empty approval decision (fail-closed).");
            boolean timedOut = !resolved.approved()
                    && resolved.reason() != null
                    && resolved.reason().toLowerCase().contains("timeout");
            return new ApprovalOutcome(resolved, timedOut);
        } catch (CompletionException ex) {
            future.cancel(false);
            if (ex.getCause() instanceof TimeoutException) {
                log.warn("[HITL] [TIMEOUT] tool={}, timeoutSeconds={}", request.toolName(), timeoutSeconds);
                return new ApprovalOutcome(
                        ApprovalDecision.deny(
                                "Unable to process the request due to timeout: human approval for tool '%s' was not received within %ds. Inform the user clearly and do not retry."
                                        .formatted(request.toolName(), timeoutSeconds)
                        ),
                        true
                );
            }
            log.warn("[HITL] [ERROR] tool={}, error={}", request.toolName(), ex.getMessage());
            return new ApprovalOutcome(ApprovalDecision.deny("Human approval failed (fail-closed deny)."), false);
        } catch (Exception ex) {
            future.cancel(false);
            log.warn("[HITL] [ERROR] tool={}, error={}", request.toolName(), ex.getMessage());
            return new ApprovalOutcome(ApprovalDecision.deny("Human approval failed (fail-closed deny)."), false);
        }
    }

    private record ApprovalOutcome(ApprovalDecision decision, boolean timedOut) {
    }

    private static String buildApprovalRequestId(String key) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        if (key == null || key.isBlank()) {
            return "hitl-" + UUID.randomUUID();
        }
        String trimmed = key.trim();
        String prefix = trimmed.length() > 110 ? trimmed.substring(0, 110) : trimmed;
        return prefix + ":" + suffix;
    }
}
