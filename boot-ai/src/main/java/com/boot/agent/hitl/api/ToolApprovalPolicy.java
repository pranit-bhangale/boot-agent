package com.boot.agent.hitl.api;

import com.boot.agent.hitl.api.HitlProperties.ApprovalMode;

import java.util.Set;

/**
 * Policy controlling which tool calls require interactive human confirmation.
 */
public interface ToolApprovalPolicy {

    boolean requiresApproval(String toolName, boolean readOnlyHint);

    ApprovalMode currentMode();

    void setMode(ApprovalMode mode);

    void allowForSession(String toolName);

    void resetSessionAllowlist();

    Set<String> sessionAllowlist();
}
