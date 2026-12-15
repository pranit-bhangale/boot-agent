package com.boot.agent.hitl.api;

import com.boot.agent.hitl.api.HitlProperties.ApprovalMode;

import java.util.Set;

/**
 * Policy controlling which tool calls require interactive human confirmation.
 */
public interface ToolApprovalPolicy {

    boolean requiresApproval(String toolName, boolean readOnlyHint);

    boolean requiresApproval(String conversationId, String toolName, boolean readOnlyHint);

    ApprovalMode currentMode();

    void setMode(ApprovalMode mode);

    void allowForSession(String toolName);

    void allowForSession(String conversationId, String toolName);

    void resetSessionAllowlist();

    void resetSessionAllowlist(String conversationId);

    Set<String> sessionAllowlist();

    Set<String> sessionAllowlist(String conversationId);
}
