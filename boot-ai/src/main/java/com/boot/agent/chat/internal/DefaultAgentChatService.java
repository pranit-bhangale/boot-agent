package com.boot.agent.chat.internal;

import com.boot.agent.chat.api.AgentChatService;
import com.boot.agent.chat.api.ChatTurnCompletedEvent;
import com.boot.agent.guardrail.api.GuardrailService;
import com.boot.agent.guardrail.api.GuardrailViolationException;
import com.boot.agent.hitl.api.HitlConversationContext;
import com.boot.agent.hitl.api.HumanApprovalAbortException;
import com.boot.agent.shared.api.AgentJsonSupport;
import com.boot.agent.shared.api.AgentTurnResult;
import com.boot.agent.shared.api.AgentTurnResult.ToolExecutionSummary;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Default {@link AgentChatService} coordinating guardrails, bounded sessions, tool-call observation,
 * and fail-closed tool execution.
 */
@Slf4j
@Service
class DefaultAgentChatService implements AgentChatService {

    private final ObjectProvider<ChatClient> chatClientProvider;
    private final SessionService sessionService;
    private final ChatSessionManager sessionManager;
    private final GuardrailService guardrailService;
    private final ApplicationEventPublisher events;

    DefaultAgentChatService(
            ObjectProvider<ChatClient> chatClientProvider,
            SessionService sessionService,
            ChatSessionManager sessionManager,
            GuardrailService guardrailService,
            ApplicationEventPublisher events
    ) {
        this.chatClientProvider = chatClientProvider;
        this.sessionService = sessionService;
        this.sessionManager = sessionManager;
        this.guardrailService = guardrailService;
        this.events = events;
    }

    private static ServerSentEvent<String> sse(String event, String data) {
        return ServerSentEvent.<String>builder().event(event).data(data).build();
    }

    @Override
    public String createConversation() {
        return this.sessionManager.issueNew();
    }

    @Override
    public AgentTurnResult ask(String prompt, String conversationId) {
        long start = System.currentTimeMillis();
        String convId = this.sessionManager.resolveOrIssue(conversationId);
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
            this.events.publishEvent(ChatTurnCompletedEvent.of(convId, false, false, duration));
            return AgentTurnResult.builder()
                    .conversationId(convId)
                    .content("Chat service is not configured. Set CHAT_KEY to enable LLM calls.")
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
        HitlConversationContext.set(convId);
        try {
            String answer = chatClient.prompt()
                    .advisors(observer)
                    .advisors(SessionAdvisors.session(convId))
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
                    .content("Turn aborted by security policy.")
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
        } finally {
            HitlConversationContext.clear();
        }
    }

    @Override
    public Flux<ServerSentEvent<String>> askStream(String prompt, String conversationId) {
        long start = System.currentTimeMillis();
        String convId = this.sessionManager.resolveOrIssue(conversationId);
        try {
            this.guardrailService.validateInput(prompt);
        } catch (GuardrailViolationException ex) {
            long duration = System.currentTimeMillis() - start;
            this.events.publishEvent(ChatTurnCompletedEvent.of(convId, true, false, duration));
            return Flux.just(
                    sse("session", convId),
                    sse("error", ex.getMessage()),
                    sse("done", "")
            );
        }

        ChatClient chatClient = this.chatClientProvider.getIfAvailable();
        if (chatClient == null) {
            long duration = System.currentTimeMillis() - start;
            this.events.publishEvent(ChatTurnCompletedEvent.of(convId, false, false, duration));
            return Flux.just(
                    sse("session", convId),
                    sse("error", "Chat service is not configured."),
                    sse("done", "")
            );
        }

        Sinks.Many<ServerSentEvent<String>> toolEvents = Sinks.many().multicast().onBackpressureBuffer();
        ToolCallObservingAdvisor observer = new ToolCallObservingAdvisor(
                event -> toolEvents.tryEmitNext(sse("tool", AgentJsonSupport.toJson(event)))
        );
        AtomicBoolean blocked = new AtomicBoolean(false);

        Flux<ServerSentEvent<String>> tokens = Flux.defer(() -> {
            HitlConversationContext.set(convId);
            return chatClient.prompt()
                    .advisors(observer)
                    .advisors(SessionAdvisors.session(convId))
                    .user(prompt)
                    .stream()
                    .content()
                    .map(token -> sse("token", AgentJsonSupport.toJson(token)))
                    .doFinally(ignored -> {
                        HitlConversationContext.clear();
                        toolEvents.tryEmitComplete();
                    });
        });

        return Flux.concat(
                Flux.just(sse("session", convId)),
                Flux.merge(tokens, toolEvents.asFlux())
                        .onErrorResume(ex -> {
                            if (ex instanceof GuardrailViolationException gve) {
                                blocked.set(true);
                                return Flux.just(sse("error", gve.getMessage()));
                            }
                            log.warn("[CHAT] [STREAM-ERROR] convId={}, error={}", convId, ex.getMessage());
                            return Flux.just(sse("error", "Unable to complete chat response."));
                        }),
                Flux.defer(() -> {
                    long duration = System.currentTimeMillis() - start;
                    this.events.publishEvent(ChatTurnCompletedEvent.of(convId, blocked.get(), false, duration));
                    return Flux.just(sse("done", ""));
                })
        );
    }

    @Override
    public void clearConversation(String conversationId) {
        String convId = this.sessionManager.resolveOrIssue(conversationId);
        this.sessionManager.revoke(convId);
        this.sessionService.delete(convId);
    }
}
