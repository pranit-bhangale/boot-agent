package com.boot.agent.logging.internal;

import com.boot.agent.logging.api.LoggingProperties;
import com.boot.agent.logging.api.SpanType;
import com.boot.agent.logging.api.TraceAdvisor;
import com.boot.agent.logging.internal.TraceContextHolder.SpanFrame;
import com.boot.agent.logging.internal.TraceContextHolder.TraceSession;
import org.jspecify.annotations.NonNull;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Spring AI advisor recording each individual LLM round-trip ({@link SpanType#LLM_CALL}),
 * including tools exposed to the model, tool calls requested by the model, model response text,
 * token usage, finish reason, and exact LLM response completion timestamp.
 */
@Component("llmTraceAdvisor")
class LlmTraceAdvisorImpl implements TraceAdvisor {

    private static final int ORDER = Ordered.LOWEST_PRECEDENCE - 50;

    private final LoggingProperties properties;

    LlmTraceAdvisorImpl(LoggingProperties properties) {
        this.properties = properties;
    }

    @Override
    public @NonNull ChatClientResponse adviseCall(@NonNull ChatClientRequest request, @NonNull CallAdvisorChain chain) {
        TraceSession session = TraceContextHolder.current();
        if (!this.properties.enabled() || session == null) return chain.nextCall(request);
        int iteration = session.llmCalls().get() + 1;
        SpanFrame frame = TraceContextHolder.pushSpan(
                SpanType.LLM_CALL, "llm-call-%d".formatted(iteration),
                buildRequestAttributes(request, iteration)
        );
        try {
            ChatClientResponse response = chain.nextCall(request);
            Map<String, Object> attrs = extractResponseAttributes(session, response);
            TraceContextHolder.popSpan(frame, "COMPLETED", attrs);
            return response;
        } catch (Throwable ex) {
            TraceContextHolder.popSpan(frame, "ERROR", Map.of("error", ex.getClass().getSimpleName()));
            throw ex;
        }
    }

    private Map<String, Object> buildRequestAttributes(ChatClientRequest request, int iteration) {
        Map<String, Object> attrs = new LinkedHashMap<>();
        attrs.put("iteration", iteration);
        attrs.put("messageCount", request.prompt().getInstructions().size());
        if (request.prompt().getOptions() instanceof ToolCallingChatOptions toolOpts) {
            List<ToolCallback> callbacks = toolOpts.getToolCallbacks();
            List<String> toolNames = callbacks != null
                    ? callbacks.stream().map(cb -> cb.getToolDefinition().name()).toList()
                    : List.of();
            attrs.put("toolsAvailableToLlm", toolNames);
        }
        return attrs;
    }

    private Map<String, Object> extractResponseAttributes(TraceSession session, ChatClientResponse response) {
        ChatResponse cr = response != null ? response.chatResponse() : null;
        if (cr == null) {
            session.recordLlmUsage(null, 0, 0, 0, 0L);
            return Map.of("llmEndTimestamp", Instant.now().toString());
        }
        StringBuilder text = new StringBuilder();
        List<AssistantMessage.ToolCall> toolCalls = new ArrayList<>();
        String finishReason = null;
        for (Generation gen : cr.getResults()) {
            if (gen.getOutput().getText() != null) text.append(gen.getOutput().getText());
            if (!gen.getOutput().getToolCalls().isEmpty()) toolCalls.addAll(gen.getOutput().getToolCalls());
            if (gen.getMetadata().getFinishReason() != null) finishReason = gen.getMetadata().getFinishReason();
        }
        return recordUsageAndBuildAttrs(session, cr.getMetadata(), finishReason, toolCalls, text.toString());
    }

    private Map<String, Object> recordUsageAndBuildAttrs(
            TraceSession session, ChatResponseMetadata metadata, String finishReason,
            List<AssistantMessage.ToolCall> toolCalls, String responseText
    ) {
        String model = metadata != null ? metadata.getModel() : null;
        Usage usage = metadata != null ? metadata.getUsage() : null;
        int promptTokens = usage != null && usage.getPromptTokens() != null ? usage.getPromptTokens() : 0;
        int completionTokens = usage != null && usage.getCompletionTokens() != null ? usage.getCompletionTokens() : 0;
        int totalTokens = usage != null && usage.getTotalTokens() != null ? usage.getTotalTokens() : 0;
        long cacheReadTokens = usage != null && usage.getCacheReadInputTokens() != null ? usage.getCacheReadInputTokens() : 0L;
        session.recordLlmUsage(model, promptTokens, completionTokens, totalTokens, cacheReadTokens);
        List<Map<String, Object>> requestedCalls = toolCalls.stream()
                .map(tc -> {
                    Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("id", tc.id());
                    entry.put("name", tc.name());
                    if (this.properties.includeToolArgs()) {
                        entry.put("arguments", TraceContextHolder.truncate(tc.arguments(), this.properties.maxPayloadChars()));
                    }
                    return entry;
                })
                .toList();
        Map<String, Object> attrs = new LinkedHashMap<>();
        attrs.put("model", model != null ? model : "unknown");
        if (metadata != null) attrs.put("responseId", metadata.getId());
        attrs.put("promptTokens", promptTokens);
        attrs.put("completionTokens", completionTokens);
        attrs.put("totalTokens", totalTokens);
        attrs.put("cacheReadTokens", cacheReadTokens);
        if (finishReason != null) attrs.put("finishReason", finishReason);
        attrs.put("toolCallsRequested", requestedCalls);
        attrs.put("llmEndTimestamp", Instant.now().toString());
        if (this.properties.includeLlmOutput()) {
            attrs.put("llmResponseText", TraceContextHolder.truncate(responseText, this.properties.maxPayloadChars()));
        }
        return attrs;
    }

    @Override
    public @NonNull Flux<ChatClientResponse> adviseStream(@NonNull ChatClientRequest request, @NonNull StreamAdvisorChain chain) {
        TraceSession session = TraceContextHolder.current();
        if (!this.properties.enabled() || session == null) return chain.nextStream(request);
        int iteration = session.llmCalls().get() + 1;
        SpanFrame frame = TraceContextHolder.pushSpan(
                SpanType.LLM_CALL, "llm-call-%d".formatted(iteration),
                buildRequestAttributes(request, iteration)
        );
        StringBuilder streamedText = new StringBuilder();
        List<AssistantMessage.ToolCall> streamedToolCalls = new ArrayList<>();
        AtomicReference<ChatResponseMetadata> lastMetadata = new AtomicReference<>();
        AtomicReference<String> finishReason = new AtomicReference<>();
        return chain.nextStream(request)
                .doOnNext(chunk -> {
                    TraceContextHolder.bind(session);
                    ChatResponse cr = chunk.chatResponse();
                    if (cr == null) return;
                    lastMetadata.set(cr.getMetadata());
                    for (Generation gen : cr.getResults()) {
                        if (gen.getOutput().getText() != null) {
                            streamedText.append(gen.getOutput().getText());
                        }
                        if (!gen.getOutput().getToolCalls().isEmpty()) {
                            streamedToolCalls.addAll(gen.getOutput().getToolCalls());
                        }
                        if (gen.getMetadata().getFinishReason() != null) {
                            finishReason.set(gen.getMetadata().getFinishReason());
                        }
                    }
                })
                .doOnError(ex -> {
                    TraceContextHolder.bind(session);
                    TraceContextHolder.popSpan(frame, "ERROR", Map.of("error", ex.getClass().getSimpleName()));
                })
                .doOnComplete(() -> {
                    TraceContextHolder.bind(session);
                    Map<String, Object> attrs = recordUsageAndBuildAttrs(
                            session, lastMetadata.get(), finishReason.get(),
                            streamedToolCalls, streamedText.toString()
                    );
                    TraceContextHolder.popSpan(frame, "COMPLETED", attrs);
                });
    }

    @Override
    public int getOrder() {
        return ORDER;
    }

    @Override
    public @NonNull String getName() {
        return "LlmTraceAdvisor";
    }
}
