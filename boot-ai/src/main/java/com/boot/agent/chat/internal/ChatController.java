package com.boot.agent.chat.internal;

import com.boot.agent.chat.api.AgentChatService;
import com.boot.agent.shared.api.AgentTurnResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Builder;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

/**
 * Public REST &amp; SSE chat controller protected by input/output guardrails,
 * sliding-window rate limiting, and server-issued opaque session identifiers.
 */
@RestController
@RequestMapping("/api/v1/chat")
class ChatController {

    private final AgentChatService chatService;
    private final ChatRateLimiter rateLimiter;

    ChatController(AgentChatService chatService, ChatRateLimiter rateLimiter) {
        this.chatService = chatService;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/session")
    ResponseEntity<SessionCreated> createSession(HttpServletRequest request) {
        this.rateLimiter.checkAllowed(clientKey(request));
        return ResponseEntity.ok(SessionCreated.builder()
                .conversationId(this.chatService.createConversation())
                .build());
    }

    @PostMapping
    ResponseEntity<AgentTurnResult> chat(
            @Valid @RequestBody ChatPayload payload,
            HttpServletRequest request
    ) {
        this.rateLimiter.checkAllowed(clientKey(request));
        AgentTurnResult result = this.chatService.ask(payload.message(), payload.conversationId());
        return ResponseEntity.ok()
                .header("X-Conversation-Id", result.conversationId())
                .body(result);
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    ResponseEntity<Flux<ServerSentEvent<String>>> stream(
            @Valid @RequestBody ChatPayload payload,
            HttpServletRequest request
    ) {
        this.rateLimiter.checkAllowed(clientKey(request));
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_EVENT_STREAM)
                .body(this.chatService.askStream(payload.message(), payload.conversationId()));
    }

    @DeleteMapping("/session/{conversationId}")
    ResponseEntity<Void> clearSession(@PathVariable String conversationId, HttpServletRequest request) {
        this.rateLimiter.checkAllowed(clientKey(request));
        this.chatService.clearConversation(conversationId);
        return ResponseEntity.noContent().build();
    }

    private static String clientKey(HttpServletRequest request) {
        return request != null ? request.getRemoteAddr() : "anonymous";
    }

    @Builder
    record ChatPayload(
            @NotBlank @Size(max = 4000) String message,
            @Size(max = 64) String conversationId
    ) {
    }

    @Builder
    record SessionCreated(String conversationId) {
    }
}
