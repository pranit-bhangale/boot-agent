package com.boot.agent.hitl.api;

import java.util.List;

/**
 * Web operator SPI for inspecting and resolving pending HITL tool approval requests.
 */
public interface WebApprovalService {

    List<ToolCallApprovalRequest> listPending();

    boolean submitDecision(String toolCallId, ApprovalDecision decision);
}
