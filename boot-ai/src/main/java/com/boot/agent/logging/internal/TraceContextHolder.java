package com.boot.agent.logging.internal;

import com.boot.agent.logging.api.LoggingProperties;
import com.boot.agent.logging.api.SpanType;
import com.boot.agent.logging.api.Trace;
import com.boot.agent.logging.api.Trace.GuardrailTraceSummary;
import com.boot.agent.logging.api.Trace.HitlTraceSummary;
import com.boot.agent.logging.api.Trace.TokenUsageSummary;
import com.boot.agent.logging.api.TraceSpan;
import io.opentelemetry.api.trace.Span;
import lombok.Builder;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * ThreadLocal-backed trace context manager maintaining parent-child {@link TraceSpan} stacks
 * across a single conversation turn (including REST, SSE streaming, and virtual threads).
 */
final class TraceContextHolder {

    private static final ThreadLocal<TraceSession> ACTIVE_SESSION = new ThreadLocal<>();
    private static final ThreadLocal<Deque<SpanFrame>> FRAME_STACK = ThreadLocal.withInitial(ArrayDeque::new);

    private TraceContextHolder() {
    }

    static TraceSession startTrace(String channel, String userPrompt, String requestedConversationId, LoggingProperties props) {
        String traceId = resolveOtelTraceId();
        String rootSpanId = newSpanId();
        String safePrompt = props.includePrompts() ? truncate(userPrompt, props.maxPayloadChars()) : "[REDACTED]";
        TraceSession session = new TraceSession(traceId, rootSpanId, channel, safePrompt, requestedConversationId);
        ACTIVE_SESSION.set(session);
        Deque<SpanFrame> stack = FRAME_STACK.get();
        stack.clear();
        Map<String, Object> rootAttrs = new LinkedHashMap<>();
        rootAttrs.put("channel", channel);
        if (props.includePrompts() && userPrompt != null) rootAttrs.put("promptLength", userPrompt.length());
        stack.push(SpanFrame.builder()
                .spanId(rootSpanId)
                .parentSpanId(null)
                .type(SpanType.CHAT_TURN)
                .name("chat-turn")
                .startTime(Instant.now())
                .attributes(rootAttrs)
                .build());
        return session;
    }

    private static String resolveOtelTraceId() {
        try {
            Span span = Span.current();
            if (span != null && span.getSpanContext().isValid()) return span.getSpanContext().getTraceId();
        } catch (Exception ignored) {
        }
        return UUID.randomUUID().toString().replace("-", "");
    }

    static String newSpanId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    static String truncate(String text, int maxChars) {
        if (text == null) return null;
        if (text.length() <= maxChars) return text;
        return "%s...[TRUNCATED]".formatted(text.substring(0, maxChars));
    }

    static TraceSession current() {
        return ACTIVE_SESSION.get();
    }

    static void bind(TraceSession session) {
        if (session == null) {
            clear();
            return;
        }
        ACTIVE_SESSION.set(session);
    }

    static void clear() {
        ACTIVE_SESSION.remove();
        FRAME_STACK.remove();
    }

    static SpanFrame pushSpan(SpanType type, String name, Map<String, Object> initialAttrs) {
        TraceSession session = ACTIVE_SESSION.get();
        if (session == null) return null;
        Deque<SpanFrame> stack = FRAME_STACK.get();
        String parentSpanId = stack.peek() != null ? stack.peek().spanId() : session.rootSpanId();
        SpanFrame frame = SpanFrame.builder()
                .spanId(newSpanId())
                .parentSpanId(parentSpanId)
                .type(type)
                .name(name)
                .startTime(Instant.now())
                .attributes(initialAttrs != null ? new LinkedHashMap<>(initialAttrs) : new LinkedHashMap<>())
                .build();
        stack.push(frame);
        return frame;
    }

    static SpanType peekSpanType() {
        SpanFrame top = FRAME_STACK.get().peek();
        return top != null ? top.type() : null;
    }

    static void popSpan(SpanFrame expectedFrame, String status, Map<String, Object> extraAttrs) {
        TraceSession session = ACTIVE_SESSION.get();
        if (session == null || expectedFrame == null) return;
        Deque<SpanFrame> stack = FRAME_STACK.get();
        if (!stack.isEmpty() && stack.peek() == expectedFrame) stack.pop();
        else stack.remove(expectedFrame);
        Instant end = Instant.now();
        long durationMs = Math.max(0L, Duration.between(expectedFrame.startTime(), end).toMillis());
        Map<String, Object> merged = new LinkedHashMap<>(expectedFrame.attributes());
        if (extraAttrs != null) merged.putAll(extraAttrs);
        session.addSpan(TraceSpan.builder()
                .spanId(expectedFrame.spanId())
                .parentSpanId(expectedFrame.parentSpanId())
                .spanType(expectedFrame.type())
                .name(expectedFrame.name())
                .status(status)
                .startTime(expectedFrame.startTime())
                .endTime(end)
                .durationMs(durationMs)
                .attributes(Collections.unmodifiableMap(merged))
                .build());
    }

    static Trace finishRoot(TraceSession session, int turnSequence, LoggingProperties props) {
        if (session == null) return null;
        Deque<SpanFrame> stack = FRAME_STACK.get();
        SpanFrame rootFrame = null;
        while (!stack.isEmpty()) {
            SpanFrame frame = stack.pop();
            if (frame.type() == SpanType.CHAT_TURN) {
                rootFrame = frame;
                break;
            }
            Instant now = Instant.now();
            session.addSpan(TraceSpan.builder()
                    .spanId(frame.spanId())
                    .parentSpanId(frame.parentSpanId())
                    .spanType(frame.type())
                    .name(frame.name())
                    .status("UNCLOSED")
                    .startTime(frame.startTime())
                    .endTime(now)
                    .durationMs(Math.max(0L, Duration.between(frame.startTime(), now).toMillis()))
                    .attributes(frame.attributes())
                    .build());
        }

        Instant endTime = Instant.now();
        long durationMs = Math.max(0L, Duration.between(session.startTime(), endTime).toMillis());
        String finalResp = props.includeLlmOutput()
                ? truncate(session.finalResponse().get(), props.maxPayloadChars()) : "[REDACTED]";
        Map<String, Object> rootAttrs = new LinkedHashMap<>();
        if (rootFrame != null) rootAttrs.putAll(rootFrame.attributes());
        rootAttrs.put("conversationId", session.conversationId().get());
        rootAttrs.put("finalStatus", session.finalStatus().get());
        rootAttrs.put("totalTokens", session.totalTokens().get());
        rootAttrs.put("toolsCalled", session.uniqueToolsCalled());
        TraceSpan rootSpan = TraceSpan.builder()
                .spanId(session.rootSpanId())
                .parentSpanId(null)
                .spanType(SpanType.CHAT_TURN)
                .name("chat-turn")
                .status(session.finalStatus().get())
                .startTime(session.startTime())
                .endTime(endTime)
                .durationMs(durationMs)
                .attributes(Collections.unmodifiableMap(rootAttrs))
                .build();
        List<TraceSpan> orderedSpans = new ArrayList<>(session.spans().size() + 1);
        orderedSpans.add(rootSpan);
        orderedSpans.addAll(session.spans());
        return Trace.builder()
                .schemaVersion("1.0")
                .eventId(UUID.randomUUID().toString())
                .traceId(session.traceId())
                .conversationId(session.conversationId().get())
                .turnSequence(turnSequence)
                .channel(session.channel())
                .timestamp(session.startTime())
                .endTime(endTime)
                .durationMs(durationMs)
                .userPrompt(session.userPrompt())
                .finalResponse(finalResp)
                .finalStatus(session.finalStatus().get())
                .blockedByGuardrail(session.blockedByGuardrail().get())
                .abortedByHuman(session.abortedByHuman().get())
                .tokenSummary(TokenUsageSummary.builder()
                        .model(session.model().get())
                        .llmCalls(session.llmCalls().get())
                        .promptTokens(session.promptTokens().get())
                        .completionTokens(session.completionTokens().get())
                        .totalTokens(session.totalTokens().get())
                        .cacheReadTokens(session.cacheReadTokens().get())
                        .build())
                .guardrailSummary(GuardrailTraceSummary.builder()
                        .blocked(session.blockedByGuardrail().get())
                        .blockedPhase(session.blockedPhase().get())
                        .blockedRule(session.blockedRule().get())
                        .checksCount(session.guardrailChecks().get())
                        .build())
                .hitlSummary(HitlTraceSummary.builder()
                        .mode(session.hitlMode().get())
                        .approvedCount(session.hitlApproved().get())
                        .deniedCount(session.hitlDenied().get())
                        .abortedCount(session.hitlAborted().get())
                        .build())
                .toolsCalled(session.uniqueToolsCalled())
                .spans(orderedSpans)
                .build();
    }

    @Builder
    record SpanFrame(
            String spanId,
            String parentSpanId,
            SpanType type,
            String name,
            Instant startTime,
            Map<String, Object> attributes
    ) {
    }

    static final class TraceSession {
        private final String traceId;
        private final String rootSpanId;
        private final String channel;
        private final String userPrompt;
        private final Instant startTime = Instant.now();
        private final AtomicReference<String> conversationId;
        private final AtomicReference<String> finalResponse = new AtomicReference<>("");
        private final AtomicReference<String> finalStatus = new AtomicReference<>("IN_PROGRESS");
        private final AtomicBoolean blockedByGuardrail = new AtomicBoolean(false);
        private final AtomicBoolean abortedByHuman = new AtomicBoolean(false);
        private final AtomicReference<String> blockedPhase = new AtomicReference<>();
        private final AtomicReference<String> blockedRule = new AtomicReference<>();
        private final AtomicInteger guardrailChecks = new AtomicInteger(0);
        private final AtomicReference<String> model = new AtomicReference<>("unknown");
        private final AtomicInteger llmCalls = new AtomicInteger(0);
        private final AtomicInteger promptTokens = new AtomicInteger(0);
        private final AtomicInteger completionTokens = new AtomicInteger(0);
        private final AtomicInteger totalTokens = new AtomicInteger(0);
        private final AtomicLong cacheReadTokens = new AtomicLong(0);
        private final AtomicReference<String> hitlMode = new AtomicReference<>("UNKNOWN");
        private final AtomicInteger hitlApproved = new AtomicInteger(0);
        private final AtomicInteger hitlDenied = new AtomicInteger(0);
        private final AtomicInteger hitlAborted = new AtomicInteger(0);
        private final CopyOnWriteArrayList<String> toolsCalled = new CopyOnWriteArrayList<>();
        private final CopyOnWriteArrayList<TraceSpan> spans = new CopyOnWriteArrayList<>();

        TraceSession(String traceId, String rootSpanId, String channel, String userPrompt, String requestedConvId) {
            this.traceId = traceId;
            this.rootSpanId = rootSpanId;
            this.channel = channel;
            this.userPrompt = userPrompt;
            String initialConv = (requestedConvId != null && !requestedConvId.isBlank())
                    ? requestedConvId.trim() : "pending";
            this.conversationId = new AtomicReference<>(initialConv);
        }

        String traceId() {
            return traceId;
        }

        String rootSpanId() {
            return rootSpanId;
        }

        String channel() {
            return channel;
        }

        String userPrompt() {
            return userPrompt;
        }

        Instant startTime() {
            return startTime;
        }

        AtomicReference<String> conversationId() {
            return conversationId;
        }

        AtomicReference<String> finalResponse() {
            return finalResponse;
        }

        AtomicReference<String> finalStatus() {
            return finalStatus;
        }

        AtomicBoolean blockedByGuardrail() {
            return blockedByGuardrail;
        }

        AtomicBoolean abortedByHuman() {
            return abortedByHuman;
        }

        AtomicReference<String> blockedPhase() {
            return blockedPhase;
        }

        AtomicReference<String> blockedRule() {
            return blockedRule;
        }

        AtomicInteger guardrailChecks() {
            return guardrailChecks;
        }

        AtomicReference<String> model() {
            return model;
        }

        AtomicInteger llmCalls() {
            return llmCalls;
        }

        AtomicInteger promptTokens() {
            return promptTokens;
        }

        AtomicInteger completionTokens() {
            return completionTokens;
        }

        AtomicInteger totalTokens() {
            return totalTokens;
        }

        AtomicLong cacheReadTokens() {
            return cacheReadTokens;
        }

        AtomicReference<String> hitlMode() {
            return hitlMode;
        }

        AtomicInteger hitlApproved() {
            return hitlApproved;
        }

        AtomicInteger hitlDenied() {
            return hitlDenied;
        }

        AtomicInteger hitlAborted() {
            return hitlAborted;
        }

        List<TraceSpan> spans() {
            return spans;
        }

        void addSpan(TraceSpan span) {
            this.spans.add(span);
        }

        void recordToolCalled(String toolName) {
            if (toolName != null && !toolName.isBlank()) {
                this.toolsCalled.add(toolName);
            }
        }

        List<String> uniqueToolsCalled() {
            Set<String> unique = new LinkedHashSet<>(this.toolsCalled);
            return List.copyOf(unique);
        }

        void recordLlmUsage(String modelName, int prompt, int completion, int total, long cacheRead) {
            this.llmCalls.incrementAndGet();
            if (modelName != null && !modelName.isBlank()) {
                this.model.set(modelName);
            }
            this.promptTokens.addAndGet(Math.max(0, prompt));
            this.completionTokens.addAndGet(Math.max(0, completion));
            this.totalTokens.addAndGet(Math.max(0, total > 0 ? total : prompt + completion));
            this.cacheReadTokens.addAndGet(Math.max(0L, cacheRead));
        }

        void recordGuardrailCheck(String phase, boolean passed, String ruleName) {
            this.guardrailChecks.incrementAndGet();
            if (!passed) {
                this.blockedByGuardrail.set(true);
                this.blockedPhase.compareAndSet(null, phase);
                this.blockedRule.compareAndSet(null, ruleName);
            }
        }
    }
}
