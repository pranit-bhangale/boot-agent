package com.boot.agent.chat.internal;

import com.boot.agent.chat.api.AgentChatService;
import com.boot.agent.hitl.api.ApprovalDecision;
import com.boot.agent.hitl.api.PublicApprovalPrompt;
import com.boot.agent.hitl.api.WebApprovalService;
import com.boot.agent.shared.api.AgentTurnResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Builder;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;

import java.util.List;

/**
 * Public REST &amp; SSE chat controller protected by input/output guardrails,
 * sliding-window rate limiting, opaque session identifiers, and session-scoped HITL approvals.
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

    @GetMapping("/session/{conversationId}/approvals")
    ResponseEntity<List<PublicApprovalPrompt>> listSessionApprovals(
            @PathVariable String conversationId,
            HttpServletRequest request
    ) {
        this.rateLimiter.checkAllowed(clientKey(request));
        List<PublicApprovalPrompt> items = this.chatService.listPendingApprovals(conversationId)
                .stream()
                .map(PublicApprovalPrompt::from)
                .toList();
        return ResponseEntity.ok(items);
    }

    @PostMapping("/session/{conversationId}/approvals/{toolCallId}")
    ResponseEntity<ApprovalResult> submitSessionApproval(
            @PathVariable String conversationId,
            @PathVariable String toolCallId,
            @Valid @RequestBody ApprovalPayload payload,
            HttpServletRequest request
    ) {
        this.rateLimiter.checkAllowed(clientKey(request));
        ApprovalDecision decision = switch (payload.action()) {
            case ALLOW_ONCE -> ApprovalDecision.allowOnce();
            case ALLOW_SESSION -> ApprovalDecision.allowSession();
            case DENY -> ApprovalDecision.deny(payload.reason());
            case ABORT -> ApprovalDecision.abort(payload.reason());
        };
        try {
            WebApprovalService.DecisionStatus status =
                    this.chatService.submitApprovalDecisionWithStatus(conversationId, toolCallId, decision);
            switch (status) {
                case APPLIED -> {
                    return ResponseEntity.ok(ApprovalResult.builder()
                            .conversationId(conversationId)
                            .toolCallId(toolCallId)
                            .action(payload.action())
                            .applied(true)
                            .build());
                }
                case EXPIRED -> throw new ResponseStatusException(
                        HttpStatus.GONE,
                        "Approval request timed out; tool was not executed."
                );
                case ALREADY_RESOLVED -> throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Approval request has already been resolved."
                );
                case NOT_FOUND -> throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Pending approval not found for session."
                );
            }
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Pending approval not found for session.");
        } catch (IllegalStateException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, ex.getMessage());
        }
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

    enum ApprovalAction {
        ALLOW_ONCE,
        ALLOW_SESSION,
        DENY,
        ABORT
    }

    @Builder
    record ChatPayload(
            @NotBlank @Size(max = 4000) String message,
            @Size(max = 64) String conversationId
    ) {
    }

    @Builder
    record ApprovalPayload(
            @NotNull ApprovalAction action,
            @Size(max = 500) String reason
    ) {
    }

    @Builder
    record ApprovalResult(String conversationId, String toolCallId, ApprovalAction action, boolean applied) {
    }

    @Builder
    record SessionCreated(String conversationId) {
    }
}
