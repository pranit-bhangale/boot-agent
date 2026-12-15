package com.boot.agent.hitl.api;

import java.util.List;

/**
 * Web operator and chat-session SPI for inspecting and resolving pending HITL tool approval requests.
 */
public interface WebApprovalService {

    enum DecisionStatus {
        APPLIED,
        NOT_FOUND,
        EXPIRED,
        ALREADY_RESOLVED
    }

    List<ToolCallApprovalRequest> listPending();

    List<ToolCallApprovalRequest> listPendingForConversation(String conversationId);

    boolean submitDecision(String toolCallId, ApprovalDecision decision);

    boolean submitDecisionForConversation(String conversationId, String toolCallId, ApprovalDecision decision);

    default DecisionStatus submitDecisionWithStatus(String toolCallId, ApprovalDecision decision) {
        return submitDecision(toolCallId, decision) ? DecisionStatus.APPLIED : DecisionStatus.NOT_FOUND;
    }

    default DecisionStatus submitDecisionForConversationWithStatus(
            String conversationId,
            String toolCallId,
            ApprovalDecision decision
    ) {
        return submitDecisionForConversation(conversationId, toolCallId, decision)
                ? DecisionStatus.APPLIED
                : DecisionStatus.NOT_FOUND;
    }
}
