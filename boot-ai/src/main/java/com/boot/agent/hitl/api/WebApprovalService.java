package com.boot.agent.hitl.api;

import java.util.List;

/**
 * Web operator and chat-session SPI for inspecting and resolving pending HITL tool approval requests.
 */
public interface WebApprovalService {

    List<ToolCallApprovalRequest> listPending();

    List<ToolCallApprovalRequest> listPendingForConversation(String conversationId);

    boolean submitDecision(String toolCallId, ApprovalDecision decision);

    boolean submitDecisionForConversation(String conversationId, String toolCallId, ApprovalDecision decision);
}
