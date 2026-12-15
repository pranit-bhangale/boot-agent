package com.boot.agent.chat.api;

import com.boot.agent.hitl.api.ApprovalDecision;
import com.boot.agent.hitl.api.ToolCallApprovalRequest;
import com.boot.agent.hitl.api.WebApprovalService;
import com.boot.agent.shared.api.AgentTurnResult;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.List;

/**
 * Public entry point for public chat turns, streaming responses, and session-scoped HITL approvals.
 */
public interface AgentChatService {

    String createConversation();

    AgentTurnResult ask(String prompt, String conversationId);

    Flux<ServerSentEvent<String>> askStream(String prompt, String conversationId);

    void clearConversation(String conversationId);

    List<ToolCallApprovalRequest> listPendingApprovals(String conversationId);

    boolean submitApprovalDecision(String conversationId, String toolCallId, ApprovalDecision decision);

    default WebApprovalService.DecisionStatus submitApprovalDecisionWithStatus(
            String conversationId,
            String toolCallId,
            ApprovalDecision decision
    ) {
        return submitApprovalDecision(conversationId, toolCallId, decision)
                ? WebApprovalService.DecisionStatus.APPLIED
                : WebApprovalService.DecisionStatus.NOT_FOUND;
    }
}
