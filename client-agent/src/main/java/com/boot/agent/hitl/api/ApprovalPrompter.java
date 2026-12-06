package com.boot.agent.hitl.api;

import java.util.concurrent.CompletableFuture;

/**
 * SPI for prompting a human operator to approve or deny a pending tool call.
 * Implemented by the Spring Shell console prompter (or test/web prompters).
 */
public interface ApprovalPrompter {

    CompletableFuture<ApprovalDecision> promptAsync(ToolCallApprovalRequest request);
}
