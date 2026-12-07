package com.boot.agent.chat.internal;

import com.boot.agent.chat.api.AgentChatService;
import com.boot.agent.chat.api.ChatTurnCompletedEvent;
import com.boot.agent.guardrail.api.GuardrailService;
import com.boot.agent.guardrail.api.GuardrailViolationException;
import com.boot.agent.hitl.api.HumanApprovalAbortException;
import com.boot.agent.shared.api.AgentJsonSupport;
import com.boot.agent.shared.api.AgentTurnResult;
import com.boot.agent.shared.api.AgentTurnResult.ToolExecutionSummary;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Default {@link AgentChatService} coordinating guardrails, memory, tool-call observation,
 * and HITL execution.
 */
@Slf4j
@Service
class DefaultAgentChatService implements AgentChatService {

    private final ObjectProvider<ChatClient> chatClientProvider;
    private final ChatMemory chatMemory;
    private final GuardrailService guardrailService;
    private final ApplicationEventPublisher events;

    DefaultAgentChatService(
            ObjectProvider<ChatClient> chatClientProvider,
            ChatMemory chatMemory,
            GuardrailService guardrailService,
            ApplicationEventPublisher events
    ) {
        this.chatClientProvider = chatClientProvider;
        this.chatMemory = chatMemory;
        this.guardrailService = guardrailService;
        this.events = events;
    }

    @Override
    public AgentTurnResult ask(String prompt, String conversationId) {
        long start = System.currentTimeMillis();
        String convId = normalizeConvId(conversationId);
        try {
            this.guardrailService.validateInput(prompt);
        } catch (GuardrailViolationException ex) {
            long duration = System.currentTimeMillis() - start;
            this.events.publishEvent(ChatTurnCompletedEvent.of(convId, true, false, duration));
            return AgentTurnResult.builder()
                    .conversationId(convId)
                    .content(ex.getMessage())
                    .blockedByGuardrail(true)
                    .durationMs(duration)
                    .build();
        }

        ChatClient chatClient = this.chatClientProvider.getIfAvailable();
        if (chatClient == null) {
            long duration = System.currentTimeMillis() - start;
            return AgentTurnResult.builder()
                    .conversationId(convId)
                    .content("ChatClient is not configured. Set CHAT_KEY / spring.ai.openai.api-key to enable LLM calls.")
                    .durationMs(duration)
                    .build();
        }

        List<ToolExecutionSummary> observedTools = new CopyOnWriteArrayList<>();
        ToolCallObservingAdvisor observer = new ToolCallObservingAdvisor(event -> {
            if (event.phase() == ToolCallObservingAdvisor.Phase.COMPLETED) {
                observedTools.add(ToolExecutionSummary.builder()
                        .toolCallId(event.id())
                        .toolName(event.name())
                        .approved(true)
                        .decisionNote("completed")
                        .build());
            }
        });

        try {
            String answer = chatClient.prompt()
                    .advisors(observer)
                    .advisors(spec -> spec.param(ChatMemory.CONVERSATION_ID, convId))
                    .user(prompt)
                    .call()
                    .content();

            String safeText = answer != null ? answer : "";
            long duration = System.currentTimeMillis() - start;
            this.events.publishEvent(ChatTurnCompletedEvent.of(convId, false, false, duration));
            return AgentTurnResult.builder()
                    .conversationId(convId)
                    .content(safeText)
                    .toolExecutions(observedTools)
                    .durationMs(duration)
                    .build();
        } catch (HumanApprovalAbortException ex) {
            long duration = System.currentTimeMillis() - start;
            this.events.publishEvent(ChatTurnCompletedEvent.of(convId, false, true, duration));
            return AgentTurnResult.builder()
                    .conversationId(convId)
                    .content("Turn aborted: " + ex.getMessage())
                    .abortedByHuman(true)
                    .toolExecutions(observedTools)
                    .durationMs(duration)
                    .build();
        } catch (GuardrailViolationException ex) {
            long duration = System.currentTimeMillis() - start;
            this.events.publishEvent(ChatTurnCompletedEvent.of(convId, true, false, duration));
            return AgentTurnResult.builder()
                    .conversationId(convId)
                    .content(ex.getMessage())
                    .blockedByGuardrail(true)
                    .toolExecutions(observedTools)
                    .durationMs(duration)
                    .build();
        }
    }

    @Override
    public Flux<ServerSentEvent<String>> askStream(String prompt, String conversationId) {
        String convId = normalizeConvId(conversationId);
        try {
            this.guardrailService.validateInput(prompt);
        } catch (GuardrailViolationException ex) {
            return Flux.just(
                    sse("error", ex.getMessage()),
                    sse("done", "")
            );
        }

        ChatClient chatClient = this.chatClientProvider.getIfAvailable();
        if (chatClient == null) {
            return Flux.just(
                    sse("error", "ChatClient not configured (missing CHAT_KEY)."),
                    sse("done", "")
            );
        }

        Sinks.Many<ServerSentEvent<String>> toolEvents = Sinks.many().multicast().onBackpressureBuffer();
        ToolCallObservingAdvisor observer = new ToolCallObservingAdvisor(
                event -> toolEvents.tryEmitNext(sse("tool", AgentJsonSupport.toJson(event)))
        );

        Flux<ServerSentEvent<String>> tokens = chatClient.prompt()
                .advisors(observer)
                .advisors(spec -> spec.param(ChatMemory.CONVERSATION_ID, convId))
                .user(prompt)
                .stream()
                .content()
                .map(token -> sse("token", AgentJsonSupport.toJson(token)))
                .doFinally(ignored -> toolEvents.tryEmitComplete());

        return Flux.merge(tokens, toolEvents.asFlux())
                .onErrorResume(ex -> Flux.just(sse("error", ex.getMessage() != null ? ex.getMessage() : "Stream error")))
                .concatWith(Flux.just(sse("done", "")));
    }

    @Override
    public void clearConversation(String conversationId) {
        this.chatMemory.clear(normalizeConvId(conversationId));
    }

    private static String normalizeConvId(String conversationId) {
        return (conversationId != null && !conversationId.isBlank()) ? conversationId.trim() : "default";
    }

    private static ServerSentEvent<String> sse(String event, String data) {
        return ServerSentEvent.<String>builder().event(event).data(data).build();
    }
}
