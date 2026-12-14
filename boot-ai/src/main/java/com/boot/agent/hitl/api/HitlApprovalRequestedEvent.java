package com.boot.agent.hitl.api;

/**
 * Domain event published when a tool call is queued for interactive human approval.
 */
public record HitlApprovalRequestedEvent(ToolCallApprovalRequest request) {
}
