package com.boot.mcp.audit.internal;

import com.boot.mcp.prompt.api.PromptRenderEvent;
import com.boot.mcp.resource.api.ResourceAccessEvent;
import com.boot.mcp.security.api.SecurityAuditEvent;
import com.boot.mcp.tool.api.ToolExecutionEvent;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Asynchronous event listener recording structured audit logs and Micrometer metrics
 * on virtual threads without blocking MCP request handling.
 */
@Slf4j
@Component
class McpAuditListener {

    private final MeterRegistry meters;

    McpAuditListener(MeterRegistry meters) {
        this.meters = meters;
    }

    @Async
    @EventListener
    void onToolExecution(ToolExecutionEvent event) {
        this.meters.counter(
                "boot.mcp.tool.executions",
                "tool", event.toolName(),
                "status", event.status()).increment();
        log.info("[AUDIT] [TOOL] tool={}, connector={}, caller={}, status={}, durationMs={}",
                event.toolName(), event.connectorId(), event.callerSubject(), event.status(), event.durationMs());
    }

    @Async
    @EventListener
    void onResourceAccess(ResourceAccessEvent event) {
        this.meters.counter(
                "boot.mcp.resource.reads",
                "status", event.status()).increment();
        log.info("[AUDIT] [RESOURCE] uri={}, caller={}, status={}, durationMs={}",
                event.uri(), event.callerSubject(), event.status(), event.durationMs());
    }

    @Async
    @EventListener
    void onPromptRender(PromptRenderEvent event) {
        this.meters.counter(
                "boot.mcp.prompt.renders",
                "prompt", event.promptName()).increment();
        log.info("[AUDIT] [PROMPT] prompt={}, caller={}", event.promptName(), event.callerSubject());
    }

    @Async
    @EventListener
    void onSecurityEvent(SecurityAuditEvent event) {
        this.meters.counter(
                "boot.mcp.security.events",
                "action", event.action(),
                "outcome", event.outcome()).increment();
        log.info("[AUDIT] [SECURITY] subject={}, clientId={}, action={}, outcome={}, detail={}",
                event.subject(), event.clientId(), event.action(), event.outcome(), event.detail());
    }
}
