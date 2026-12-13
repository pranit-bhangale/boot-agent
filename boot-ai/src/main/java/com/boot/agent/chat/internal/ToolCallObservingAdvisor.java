package com.boot.agent.chat.internal;

import lombok.Builder;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Observes intermediate tool-call start and completion events inside Spring AI's advisor loop.
 */
@Slf4j
class ToolCallObservingAdvisor implements CallAdvisor, StreamAdvisor {

    static final int ORDER = ToolCallingAdvisor.DEFAULT_ORDER + 100;

    private final Consumer<ToolEvent> listener;
    private final Set<String> started = ConcurrentHashMap.newKeySet();
    private final Set<String> completed = ConcurrentHashMap.newKeySet();

    ToolCallObservingAdvisor(Consumer<ToolEvent> listener) {
        this.listener = listener;
    }

    @Override
    public @NonNull ChatClientResponse adviseCall(@NonNull ChatClientRequest request, @NonNull CallAdvisorChain chain) {
        emitCompletions(request);
        ChatClientResponse response = chain.nextCall(request);
        emitStarts(response);
        return response;
    }

    @Override
    public @NonNull Flux<ChatClientResponse> adviseStream(@NonNull ChatClientRequest request, @NonNull StreamAdvisorChain chain) {
        emitCompletions(request);
        return chain.nextStream(request).doOnNext(this::emitStarts);
    }

    private void emitCompletions(ChatClientRequest request) {
        request.prompt().getInstructions().stream()
                .filter(ToolResponseMessage.class::isInstance)
                .map(ToolResponseMessage.class::cast)
                .flatMap(msg -> msg.getResponses().stream())
                .filter(resp -> {
                    String id = StringUtils.hasText(resp.id()) ? resp.id() : resp.name();
                    return (this.started.contains(id) || this.started.contains(resp.name()) || this.started.isEmpty())
                            && this.completed.add(id);
                })
                .forEach(resp -> {
                    String id = StringUtils.hasText(resp.id()) ? resp.id() : resp.name();
                    log.debug("[CHAT] [TOOL-COMPLETED] tool={}, bytes={}", resp.name(), resp.responseData().length());
                    this.listener.accept(ToolEvent.builder()
                            .id(id)
                            .name(resp.name())
                            .phase(Phase.COMPLETED)
                            .responseData(resp.responseData())
                            .build());
                });
    }

    private void emitStarts(ChatClientResponse response) {
        ChatResponse chatResponse = response.chatResponse();
        if (chatResponse == null) return;
        chatResponse.getResults()
                .stream()
                .flatMap(g -> g.getOutput()
                        .getToolCalls()
                        .stream())
                .filter(tc -> StringUtils.hasText(tc.name()))
                .filter(tc -> {
                    String id = StringUtils.hasText(tc.id()) ? tc.id() : tc.name();
                    return this.started.add(id);
                })
                .forEach(tc -> {
                    String id = StringUtils.hasText(tc.id()) ? tc.id() : tc.name();
                    log.debug("[CHAT] [TOOL-STARTED] tool={}", tc.name());
                    this.listener.accept(ToolEvent.builder()
                            .id(id)
                            .name(tc.name())
                            .phase(Phase.STARTED)
                            .build());
                });
    }

    @Override
    public int getOrder() {
        return ORDER;
    }

    @Override
    public @NonNull String getName() {
        return getClass().getSimpleName();
    }

    enum Phase {
        STARTED,
        COMPLETED
    }

    @Builder
    record ToolEvent(String id, String name, Phase phase, String responseData) {
    }
}
