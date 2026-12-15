package com.boot.agent.audit.internal;

import com.boot.agent.chat.api.ChatTurnCompletedEvent;
import com.boot.agent.guardrail.api.GuardrailBlockedEvent;
import com.boot.agent.hitl.api.ToolApprovalAuditEvent;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Asynchronous event listener recording agent guardrail, HITL, and chat telemetry on virtual threads.
 */
@Slf4j
@Component
class AgentAuditListener {

    private final MeterRegistry meters;

    AgentAuditListener(MeterRegistry meters) {
        this.meters = meters;
    }

    @Async
    @EventListener
    void onGuardrailBlocked(GuardrailBlockedEvent event) {
        this.meters.counter(
                "boot.agent.guardrail.blocks",
                "phase", event.phase().name(),
                "rule", event.ruleName()).increment();
        log.warn("[AUDIT] [GUARDRAIL] phase={}, rule={}, detail={}, at={}",
                event.phase(), event.ruleName(), event.targetDetail(), event.timestamp());
    }

    @Async
    @EventListener
    void onToolApproval(ToolApprovalAuditEvent event) {
        this.meters.counter(
                "boot.agent.hitl.decisions",
                "tool", event.toolName(),
                "approved", String.valueOf(event.approved())).increment();
        log.info("[AUDIT] [HITL] tool={}, callId={}, approved={}, session={}, reason={}, at={}",
                event.toolName(), event.toolCallId(), event.approved(), event.allowForSession(), event.reason(), event.timestamp());
    }

    @Async
    @EventListener
    void onChatCompleted(ChatTurnCompletedEvent event) {
        this.meters.counter(
                "boot.agent.chat.turns",
                "blocked", String.valueOf(event.blockedByGuardrail()),
                "aborted", String.valueOf(event.abortedByHuman())).increment();
        log.info("[AUDIT] [CHAT] conversation={}, blocked={}, aborted={}, durationMs={}, at={}",
                event.conversationId(), event.blockedByGuardrail(), event.abortedByHuman(), event.durationMs(), event.timestamp());
    }
}
