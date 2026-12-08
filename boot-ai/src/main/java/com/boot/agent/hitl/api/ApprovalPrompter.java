package com.boot.agent.hitl.api;

import java.util.concurrent.CompletableFuture;

/**
 * SPI for prompting a human operator to approve or deny a pending tool call.
 * Implementations may be web-based, terminal-based, or IDE-integrated.
 */
public interface ApprovalPrompter {

    CompletableFuture<ApprovalDecision> promptAsync(ToolCallApprovalRequest request);
}
