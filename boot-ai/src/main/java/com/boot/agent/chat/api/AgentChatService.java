package com.boot.agent.chat.api;

import com.boot.agent.shared.api.AgentTurnResult;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

/**
 * Orchestrates guarded, memory-aware, HITL-governed agent conversations.
 */
public interface AgentChatService {

    String createConversation();

    AgentTurnResult ask(String prompt, String conversationId);

    Flux<ServerSentEvent<String>> askStream(String prompt, String conversationId);

    void clearConversation(String conversationId);
}
