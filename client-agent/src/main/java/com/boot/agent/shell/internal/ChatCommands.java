package com.boot.agent.shell.internal;

import com.boot.agent.chat.api.AgentChatService;
import com.boot.agent.shared.api.AgentTurnResult;
import org.springframework.shell.core.command.annotation.Command;
import org.springframework.shell.core.command.annotation.Option;
import org.springframework.stereotype.Component;

/**
 * Spring Shell 4.0 commands for chatting with {@code boot-agent}.
 */
@Component
class ChatCommands {

    private final AgentChatService chatService;

    ChatCommands(AgentChatService chatService) {
        this.chatService = chatService;
    }

    @Command(
            name = "ask",
            alias = {"chat"},
            group = "Agent Chat",
            description = "Send a prompt to the AI agent (with guardrails and HITL tool approval)"
    )
    String ask(
            @Option(shortName = 'm', longName = "message", description = "Prompt message for the agent", required = true)
            String message,
            @Option(shortName = 'c', longName = "conversation", description = "Conversation memory ID", defaultValue = "default")
            String conversationId
    ) {
        AgentTurnResult result = this.chatService.ask(message, conversationId);
        StringBuilder out = new StringBuilder();
        out.append("\n").append(result.content()).append("\n");
        if (!result.toolExecutions().isEmpty()) {
            out.append("\n[Tools used: ")
                    .append(result.toolExecutions().stream()
                            .map(AgentTurnResult.ToolExecutionSummary::toolName)
                            .distinct()
                            .reduce((a, b) -> a + ", " + b)
                            .orElse(""))
                    .append("]");
        }
        out.append("\n[conversation=").append(result.conversationId())
                .append(", durationMs=").append(result.durationMs())
                .append(", blocked=").append(result.blockedByGuardrail())
                .append("]");
        return out.toString();
    }

    @Command(
            name = "chat-reset",
            group = "Agent Chat",
            description = "Clear conversation memory for a conversation ID"
    )
    String reset(
            @Option(shortName = 'c', longName = "conversation", description = "Conversation memory ID", defaultValue = "default")
            String conversationId
    ) {
        this.chatService.clearConversation(conversationId);
        return "Cleared conversation memory for '" + conversationId + "'.";
    }
}
