package com.boot.agent.chat.internal;

import com.boot.agent.chat.api.AgentChatService;
import com.boot.agent.chat.api.ChatTurnCompletedEvent;
import com.boot.agent.guardrail.api.GuardrailService;
import com.boot.agent.guardrail.api.GuardrailViolationException;
import com.boot.agent.hitl.api.ApprovalDecision;
import com.boot.agent.hitl.api.HitlApprovalRequestedEvent;
import com.boot.agent.hitl.api.HitlApprovalResolvedEvent;
import com.boot.agent.hitl.api.HitlConversationContext;
import com.boot.agent.hitl.api.HumanApprovalAbortException;
import com.boot.agent.hitl.api.PublicApprovalPrompt;
import com.boot.agent.hitl.api.ToolCallApprovalRequest;
import com.boot.agent.hitl.api.WebApprovalService;
import com.boot.agent.shared.api.AgentJsonSupport;
import com.boot.agent.shared.api.AgentTurnResult;
import com.boot.agent.shared.api.AgentTurnResult.ToolExecutionSummary;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Default {@link AgentChatService} coordinating guardrails, bounded sessions, tool-call observation,
 * real-time HITL SSE notifications, and fail-closed tool execution.
 */
@Slf4j
@Service
class DefaultAgentChatService implements AgentChatService {

    private final ObjectProvider<ChatClient> chatClientProvider;
    private final SessionService sessionService;
    private final ChatSessionManager sessionManager;
    private final GuardrailService guardrailService;
    private final ObjectProvider<WebApprovalService> webApprovalServiceProvider;
    private final ApplicationEventPublisher events;
    private final Map<String, Consumer<ToolCallApprovalRequest>> streamApprovalListeners = new ConcurrentHashMap<>();
    private final Map<String, Consumer<HitlApprovalResolvedEvent>> streamApprovalResolvedListeners = new ConcurrentHashMap<>();

    DefaultAgentChatService(
            ObjectProvider<ChatClient> chatClientProvider,
            SessionService sessionService,
            ChatSessionManager sessionManager,
            GuardrailService guardrailService,
            ObjectProvider<WebApprovalService> webApprovalServiceProvider,
            ApplicationEventPublisher events
    ) {
        this.chatClientProvider = chatClientProvider;
        this.sessionService = sessionService;
        this.sessionManager = sessionManager;
        this.guardrailService = guardrailService;
        this.webApprovalServiceProvider = webApprovalServiceProvider;
        this.events = events;
    }

    private static ServerSentEvent<String> sse(String event, String data) {
        return ServerSentEvent.<String>builder().event(event).data(data).build();
    }

    @EventListener
    void onHitlApprovalRequested(HitlApprovalRequestedEvent event) {
        if (event == null || event.request() == null) return;
        String convId = event.request().conversationId();
        if (convId == null || convId.isBlank()) return;
        Consumer<ToolCallApprovalRequest> listener = this.streamApprovalListeners.get(convId);
        if (listener != null) {
            listener.accept(event.request());
        }
    }

    @EventListener
    void onHitlApprovalResolved(HitlApprovalResolvedEvent event) {
        if (event == null) return;
        String convId = event.conversationId();
        if (convId == null || convId.isBlank()) return;
        Consumer<HitlApprovalResolvedEvent> listener = this.streamApprovalResolvedListeners.get(convId);
        if (listener != null) {
            listener.accept(event);
        }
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
                    .toolContext(Map.of(HitlConversationContext.TOOL_CONTEXT_KEY, convId))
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

        Sinks.Many<ServerSentEvent<String>> sideEvents = Sinks.many().multicast().onBackpressureBuffer();
        ToolCallObservingAdvisor observer = new ToolCallObservingAdvisor(
                event -> sideEvents.tryEmitNext(sse("tool", AgentJsonSupport.toJson(event)))
        );
        AtomicBoolean blocked = new AtomicBoolean(false);
        AtomicBoolean aborted = new AtomicBoolean(false);

        Flux<ServerSentEvent<String>> tokens = Flux.defer(() -> {
            HitlConversationContext.set(convId);
            this.streamApprovalListeners.put(
                    convId,
                    request -> sideEvents.tryEmitNext(sse(
                            "approval_required",
                            AgentJsonSupport.toJson(PublicApprovalPrompt.from(request))
                    ))
            );
            this.streamApprovalResolvedListeners.put(
                    convId,
                    resolved -> sideEvents.tryEmitNext(sse("approval_resolved", AgentJsonSupport.toJson(resolved)))
            );
            return chatClient.prompt()
                    .advisors(observer)
                    .advisors(SessionAdvisors.session(convId))
                    .toolContext(Map.of(HitlConversationContext.TOOL_CONTEXT_KEY, convId))
                    .user(prompt)
                    .stream()
                    .content()
                    .doOnEach(signal -> HitlConversationContext.set(convId))
                    .map(token -> sse("token", AgentJsonSupport.toJson(token)))
                    .doFinally(ignored -> {
                        this.streamApprovalListeners.remove(convId);
                        this.streamApprovalResolvedListeners.remove(convId);
                        HitlConversationContext.clear();
                        sideEvents.tryEmitComplete();
                    });
        });

        return Flux.concat(
                Flux.just(sse("session", convId)),
                Flux.merge(tokens, sideEvents.asFlux())
                        .onErrorResume(ex -> {
                            if (ex instanceof HumanApprovalAbortException hae) {
                                aborted.set(true);
                                return Flux.just(sse("aborted", AgentJsonSupport.toJson(Map.of(
                                        "message", hae.getMessage() != null ? hae.getMessage() : "Turn aborted by human operator."
                                ))));
                            }
                            if (ex instanceof GuardrailViolationException gve) {
                                blocked.set(true);
                                return Flux.just(sse("error", gve.getMessage()));
                            }
                            log.warn("[CHAT] [STREAM-ERROR] convId={}, error={}", convId, ex.getMessage());
                            return Flux.just(sse("error", "Unable to complete chat response."));
                        }),
                Flux.defer(() -> {
                    long duration = System.currentTimeMillis() - start;
                    this.events.publishEvent(ChatTurnCompletedEvent.of(convId, blocked.get(), aborted.get(), duration));
                    return Flux.just(sse("done", ""));
                })
        );
    }

    @Override
    public void clearConversation(String conversationId) {
        String convId = this.sessionManager.validateActive(conversationId);
        this.sessionManager.revoke(convId);
        this.sessionService.delete(convId);
    }

    @Override
    public List<ToolCallApprovalRequest> listPendingApprovals(String conversationId) {
        String convId = this.sessionManager.validateActive(conversationId);
        WebApprovalService service = this.webApprovalServiceProvider.getIfAvailable();
        return service != null ? service.listPendingForConversation(convId) : List.of();
    }

    @Override
    public boolean submitApprovalDecision(String conversationId, String toolCallId, ApprovalDecision decision) {
        return submitApprovalDecisionWithStatus(conversationId, toolCallId, decision)
                == WebApprovalService.DecisionStatus.APPLIED;
    }

    @Override
    public WebApprovalService.DecisionStatus submitApprovalDecisionWithStatus(
            String conversationId,
            String toolCallId,
            ApprovalDecision decision
    ) {
        String convId = this.sessionManager.validateActive(conversationId);
        WebApprovalService service = this.webApprovalServiceProvider.getIfAvailable();
        if (service == null) {
            throw new IllegalStateException("Web HITL approval is disabled.");
        }
        return service.submitDecisionForConversationWithStatus(convId, toolCallId, decision);
    }
}
