package com.boot.agent.chat.internal;

import com.boot.agent.chat.api.AgentChatService;
import com.boot.agent.shared.api.AgentTurnResult;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

/**
 * Optional REST &amp; SSE chat endpoint running alongside Spring Shell when WebMVC is active.
 */
@RestController
@RequestMapping("/api/v1/chat")
class ChatController {

    private final AgentChatService chatService;

    ChatController(AgentChatService chatService) {
        this.chatService = chatService;
    }

    @PostMapping
    AgentTurnResult chat(@RequestBody ChatPayload payload) {
        return this.chatService.ask(payload.message(), payload.conversationId());
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    Flux<ServerSentEvent<String>> stream(@RequestBody ChatPayload payload) {
        return this.chatService.askStream(payload.message(), payload.conversationId());
    }

    record ChatPayload(@NotBlank String message, String conversationId) {
    }
}
