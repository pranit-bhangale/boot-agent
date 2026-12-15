package com.boot.agent.logging.internal;

import com.boot.agent.guardrail.api.GuardrailResult;
import com.boot.agent.guardrail.api.GuardrailViolation;
import com.boot.agent.guardrail.api.GuardrailViolationException;
import com.boot.agent.guardrail.api.ValidationPhase;
import com.boot.agent.hitl.api.HumanApprovalAbortException;
import com.boot.agent.hitl.api.ToolApprovalPolicy;
import com.boot.agent.logging.api.LoggingProperties;
import com.boot.agent.logging.api.SpanType;
import com.boot.agent.logging.api.Trace;
import com.boot.agent.logging.api.TraceCompletedEvent;
import com.boot.agent.logging.internal.TraceContextHolder.SpanFrame;
import com.boot.agent.logging.internal.TraceContextHolder.TraceSession;
import com.boot.agent.shared.api.AgentTurnResult;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.model.tool.ToolCallDecision;
import org.springframework.ai.model.tool.ToolCallDecisions;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * AOP aspect capturing parent-child trace spans into {@link TraceContextHolder}'s {@code ThreadLocal}
 * across chat turns, 4-phase guardrails, HITL decisions, and tool executions, then publishing
 * {@link TraceCompletedEvent} once the final response completes.
 */
@Slf4j
@Aspect
@Component
class TraceAspect {

    private final LoggingProperties properties;
    private final TraceTurnSequenceStore sequenceStore;
    private final ApplicationEventPublisher events;
    private final ToolApprovalPolicy approvalPolicy;

    TraceAspect(
            LoggingProperties properties,
            TraceTurnSequenceStore sequenceStore,
            ApplicationEventPublisher events,
            ToolApprovalPolicy approvalPolicy
    ) {
        this.properties = properties;
        this.sequenceStore = sequenceStore;
        this.events = events;
        this.approvalPolicy = approvalPolicy;
    }

    @Around("execution(* com.boot.agent.chat.api.AgentChatService.ask(..))")
    Object traceAsk(ProceedingJoinPoint pjp) throws Throwable {
        if (!this.properties.enabled()) return pjp.proceed();
        Object[] args = pjp.getArgs();
        String prompt = args.length > 0 && args[0] instanceof String s ? s : "";
        String requestedConvId = args.length > 1 && args[1] instanceof String s ? s : null;
        TraceSession session = TraceContextHolder.startTrace("REST", prompt, requestedConvId, this.properties);
        session.hitlMode().set(this.approvalPolicy.currentMode().name());
        try {
            Object ret = pjp.proceed();
            if (ret instanceof AgentTurnResult result) {
                if (result.conversationId() != null) session.conversationId().set(result.conversationId());
                session.finalResponse().set(result.content() != null ? result.content() : "");
                if (result.blockedByGuardrail()) {
                    session.blockedByGuardrail().set(true);
                    session.finalStatus().set("BLOCKED_GUARDRAIL");
                } else if (result.abortedByHuman()) {
                    session.abortedByHuman().set(true);
                    session.finalStatus().set("ABORTED_HITL");
                } else {
                    session.finalStatus().set("COMPLETED");
                }
            } else {
                session.finalStatus().set("COMPLETED");
            }
            return ret;
        } catch (Throwable ex) {
            session.finalStatus().set("ERROR");
            session.finalResponse().set(ex.getClass().getSimpleName());
            throw ex;
        } finally {
            try {
                publishCompletedTrace(session);
            } finally {
                TraceContextHolder.clear();
            }
        }
    }

    private void publishCompletedTrace(TraceSession session) {
        int seq = this.sequenceStore.nextTurnSequence(session.conversationId().get());
        Trace trace = TraceContextHolder.finishRoot(session, seq, this.properties);
        if (trace != null) this.events.publishEvent(TraceCompletedEvent.of(this.properties.kafkaTopic(), trace));
    }

    @Around("execution(* com.boot.agent.chat.api.AgentChatService.askStream(..))")
    @SuppressWarnings("unchecked")
    Object traceAskStream(ProceedingJoinPoint pjp) throws Throwable {
        if (!this.properties.enabled()) return pjp.proceed();
        Object[] args = pjp.getArgs();
        String prompt = args.length > 0 && args[0] instanceof String s ? s : "";
        String requestedConvId = args.length > 1 && args[1] instanceof String s ? s : null;
        TraceSession session = TraceContextHolder.startTrace("SSE", prompt, requestedConvId, this.properties);
        session.hitlMode().set(this.approvalPolicy.currentMode().name());
        Flux<ServerSentEvent<String>> rawFlux;
        try {
            rawFlux = (Flux<ServerSentEvent<String>>) pjp.proceed();
        } catch (Throwable ex) {
            session.finalStatus().set("ERROR");
            publishCompletedTrace(session);
            TraceContextHolder.clear();
            throw ex;
        } finally {
            TraceContextHolder.clear();
        }
        StringBuilder responseBuffer = new StringBuilder();
        AtomicBoolean published = new AtomicBoolean(false);
        return Flux.defer(() -> {
            TraceContextHolder.bind(session);
            return rawFlux
                    .doOnEach(_ -> TraceContextHolder.bind(session))
                    .doOnNext(sse -> {
                        String ev = sse.event();
                        String data = sse.data();
                        if ("session".equals(ev) && data != null && !data.isBlank()) {
                            session.conversationId().set(data.trim());
                        } else if ("token".equals(ev) && data != null) {
                            responseBuffer.append(unquoteJsonString(data));
                        } else if ("aborted".equals(ev)) {
                            session.abortedByHuman().set(true);
                            session.finalStatus().set("ABORTED_HITL");
                            if (data != null) responseBuffer.append(data);
                        } else if ("error".equals(ev)) {
                            if (session.blockedByGuardrail().get()) {
                                session.finalStatus().set("BLOCKED_GUARDRAIL");
                            } else {
                                session.finalStatus().set("ERROR");
                            }
                            if (data != null) responseBuffer.append(data);
                        }
                    })
                    .doOnError(ex -> {
                        session.finalStatus().set("ERROR");
                        if (ex instanceof GuardrailViolationException) {
                            session.blockedByGuardrail().set(true);
                            session.finalStatus().set("BLOCKED_GUARDRAIL");
                        }
                    })
                    .doFinally(_ -> {
                        try {
                            TraceContextHolder.bind(session);
                            if ("IN_PROGRESS".equals(session.finalStatus().get())) {
                                session.finalStatus().set(
                                        session.blockedByGuardrail().get() ? "BLOCKED_GUARDRAIL" : "COMPLETED"
                                );
                            }
                            session.finalResponse().set(responseBuffer.toString());
                            if (published.compareAndSet(false, true)) {
                                publishCompletedTrace(session);
                            }
                        } finally {
                            TraceContextHolder.clear();
                        }
                    });
        });
    }

    private static String unquoteJsonString(String raw) {
        if (raw.length() >= 2 && raw.startsWith("\"") && raw.endsWith("\"")) {
            return raw.substring(1, raw.length() - 1)
                    .replace("\\n", "\n")
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\");
        }
        return raw;
    }

    @Around("""
            execution(* com.boot.agent.guardrail.api.GuardrailService.evaluate(..)) \
            || execution(* com.boot.agent.guardrail.api.GuardrailService.validate*(..))""")
    Object traceGuardrail(ProceedingJoinPoint pjp) throws Throwable {
        TraceSession session = TraceContextHolder.current();
        if (!this.properties.enabled()
                || session == null
                || TraceContextHolder.peekSpanType() == SpanType.GUARDRAIL_CHECK) return pjp.proceed();
        String method = pjp.getSignature().getName();
        ValidationPhase phase = resolvePhase(method, pjp.getArgs());
        Map<String, Object> attrs = new LinkedHashMap<>();
        attrs.put("phase", phase.name());
        attrs.put("method", method);
        SpanFrame frame = TraceContextHolder.pushSpan(
                SpanType.GUARDRAIL_CHECK, "guardrail-%s".formatted(phase.name().toLowerCase()), attrs);
        try {
            Object result = pjp.proceed();
            if (result instanceof GuardrailResult gr) {
                boolean valid = gr.valid();
                List<String> rules = gr.violations().stream().map(GuardrailViolation::ruleName).toList();
                String firstRule = rules.isEmpty() ? null : rules.getFirst();
                session.recordGuardrailCheck(phase.name(), valid, firstRule);
                TraceContextHolder.popSpan(frame, valid ? "PASSED" : "BLOCKED", Map.of("valid", valid, "violations", rules));
            } else {
                session.recordGuardrailCheck(phase.name(), true, null);
                TraceContextHolder.popSpan(frame, "PASSED", Map.of("valid", true));
            }
            return result;
        } catch (GuardrailViolationException gve) {
            List<String> rules = gve.getViolations().stream().map(GuardrailViolation::ruleName).toList();
            String firstRule = rules.isEmpty() ? "GUARDRAIL_VIOLATION" : rules.getFirst();
            session.recordGuardrailCheck(gve.getPhase().name(), false, firstRule);
            TraceContextHolder.popSpan(frame, "BLOCKED", Map.of("valid", false, "violations", rules));
            throw gve;
        } catch (Throwable ex) {
            TraceContextHolder.popSpan(frame, "ERROR", Map.of("error", ex.getClass().getSimpleName()));
            throw ex;
        }
    }

    private static ValidationPhase resolvePhase(String methodName, Object[] args) {
        if ("validateInput".equals(methodName)) return ValidationPhase.INPUT;
        if ("validateToolCall".equals(methodName)) return ValidationPhase.TOOL_CALL;
        for (Object arg : args) {
            if (arg instanceof ValidationPhase phase) return phase;
        }
        return ValidationPhase.INPUT;
    }

    @Around("execution(* com.boot.agent.hitl.internal.ToolApprovalCoordinator.decide(..))")
    Object traceHitlDecision(ProceedingJoinPoint pjp) throws Throwable {
        TraceSession session = TraceContextHolder.current();
        if (!this.properties.enabled() || session == null) return pjp.proceed();
        Object[] args = pjp.getArgs();
        String toolName = args.length > 0 && args[0] instanceof AssistantMessage.ToolCall tc ? tc.name() : "unknown";
        String callKey = args.length > 1 && args[1] instanceof String s ? s : "";
        Map<String, Object> attrs = new LinkedHashMap<>();
        attrs.put("toolCallId", callKey);
        attrs.put("toolName", toolName);
        attrs.put("mode", this.approvalPolicy.currentMode().name());
        SpanFrame frame = TraceContextHolder.pushSpan(SpanType.HITL_DECISION, "hitl-%s".formatted(toolName), attrs);
        try {
            Object result = pjp.proceed();
            if (result instanceof ToolCallDecision decision) {
                if (decision.allowed()) {
                    session.hitlApproved().incrementAndGet();
                } else {
                    session.hitlDenied().incrementAndGet();
                }
                TraceContextHolder.popSpan(frame, decision.allowed() ? "APPROVED" : "DENIED", Map.of(
                        "allowed", decision.allowed(),
                        "reason", decision.message() != null ? decision.message() : ""
                ));
            } else {
                TraceContextHolder.popSpan(frame, "COMPLETED", Map.of());
            }
            return result;
        } catch (HumanApprovalAbortException ab) {
            session.hitlAborted().incrementAndGet();
            session.abortedByHuman().set(true);
            TraceContextHolder.popSpan(frame, "ABORTED", Map.of("reason", ab.getMessage() != null ? ab.getMessage() : ""));
            throw ab;
        } catch (Throwable ex) {
            TraceContextHolder.popSpan(frame, "ERROR", Map.of("error", ex.getClass().getSimpleName()));
            throw ex;
        }
    }

    @Around("execution(* org.springframework.ai.model.tool.ToolCallingManager.executeToolCalls(..))")
    Object traceToolExecution(ProceedingJoinPoint pjp) throws Throwable {
        TraceSession session = TraceContextHolder.current();
        if (!this.properties.enabled() || session == null) return pjp.proceed();
        Object[] args = pjp.getArgs();
        ChatResponse chatResponse = args.length > 1 && args[1] instanceof ChatResponse cr ? cr : null;
        List<AssistantMessage.ToolCall> calls = extractToolCalls(chatResponse);
        List<String> keys = extractToolKeys(chatResponse);
        ToolCallDecisions providedDecisions = args.length > 2 && args[2] instanceof ToolCallDecisions d ? d : null;
        List<Map<String, Object>> requestedSummary = new ArrayList<>(calls.size());
        for (int i = 0; i < calls.size(); i++) {
            AssistantMessage.ToolCall call = calls.get(i);
            session.recordToolCalled(call.name());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", i < keys.size() ? keys.get(i) : call.id());
            item.put("name", call.name());
            if (this.properties.includeToolArgs()) {
                item.put("arguments", TraceContextHolder.truncate(call.arguments(), this.properties.maxPayloadChars()));
            }
            if (providedDecisions != null && i < keys.size()) {
                ToolCallDecision d = providedDecisions.decisionOn(keys.get(i));
                if (d != null) item.put("decisionAllowed", d.allowed());
            }
            requestedSummary.add(item);
        }

        SpanFrame frame = TraceContextHolder.pushSpan(
                SpanType.TOOL_EXECUTION,
                calls.size() == 1 ? "tool-%s".formatted(calls.getFirst().name()) : "tool-batch-%d".formatted(calls.size()),
                Map.of("toolCalls", requestedSummary)
        );
        try {
            Object result = pjp.proceed();
            Map<String, Object> extra = new LinkedHashMap<>();
            if (result instanceof ToolExecutionResult execResult) {
                List<Map<String, Object>> responses = extractToolResponses(execResult);
                boolean anyRedacted = responses.stream().anyMatch(m -> Boolean.TRUE.equals(m.get("redacted")));
                extra.put("responses", responses);
                extra.put("anyRedacted", anyRedacted);
                extra.put("returnDirect", execResult.returnDirect());
            }
            TraceContextHolder.popSpan(frame, "COMPLETED", extra);
            return result;
        } catch (Throwable ex) {
            TraceContextHolder.popSpan(frame, "ERROR", Map.of("error", ex.getClass().getSimpleName()));
            throw ex;
        }
    }

    private static List<AssistantMessage.ToolCall> extractToolCalls(ChatResponse response) {
        if (response == null) return List.of();
        return response.getResults().stream()
                .map(Generation::getOutput)
                .filter(AssistantMessage::hasToolCalls)
                .findFirst()
                .map(AssistantMessage::getToolCalls)
                .orElse(List.of());
    }

    private static List<String> extractToolKeys(ChatResponse response) {
        if (response == null) return List.of();
        return response.getResults().stream()
                .map(Generation::getOutput)
                .filter(AssistantMessage::hasToolCalls)
                .findFirst()
                .map(ToolCallDecisions::toolCallKeys)
                .orElse(List.of());
    }

    private List<Map<String, Object>> extractToolResponses(ToolExecutionResult result) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (Message msg : result.conversationHistory()) {
            if (msg instanceof ToolResponseMessage trm) {
                for (ToolResponseMessage.ToolResponse resp : trm.getResponses()) {
                    String data = resp.responseData();
                    boolean redacted = data.contains("\"status\":\"REDACTED\"");
                    Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("id", resp.id());
                    entry.put("name", resp.name());
                    entry.put("redacted", redacted);
                    entry.put("bytes", data.length());
                    if (this.properties.includeLlmOutput()) {
                        entry.put("payload", TraceContextHolder.truncate(data, this.properties.maxPayloadChars()));
                    }
                    items.add(entry);
                }
            }
        }
        return items;
    }
}
