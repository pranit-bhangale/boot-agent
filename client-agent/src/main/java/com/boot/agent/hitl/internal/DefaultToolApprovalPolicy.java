package com.boot.agent.hitl.internal;

import com.boot.agent.hitl.api.HitlProperties;
import com.boot.agent.hitl.api.HitlProperties.ApprovalMode;
import com.boot.agent.hitl.api.ToolApprovalPolicy;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Thread-safe HITL approval policy supporting strict prompting, risk-based auto-approval
 * for explicitly trusted read-only tools, and per-session allowlists.
 */
@Component
@EnableConfigurationProperties(HitlProperties.class)
class DefaultToolApprovalPolicy implements ToolApprovalPolicy {

    private final HitlProperties properties;
    private final AtomicReference<ApprovalMode> modeRef;
    private final Set<String> sessionAllowedTools = ConcurrentHashMap.newKeySet();

    DefaultToolApprovalPolicy(HitlProperties properties) {
        this.properties = properties;
        this.modeRef = new AtomicReference<>(properties.mode());
    }

    @Override
    public boolean requiresApproval(String toolName, boolean readOnlyHint) {
        if (toolName == null || toolName.isBlank()) {
            return true;
        }
        if (this.properties.exemptInternalTools().contains(toolName)) {
            return false;
        }
        if (this.sessionAllowedTools.contains(toolName)) {
            return false;
        }
        ApprovalMode current = this.modeRef.get();
        if (current == ApprovalMode.RISK_BASED && readOnlyHint
                && this.properties.autoApprovedReadOnlyTools().contains(toolName)) {
            return false;
        }
        return true;
    }

    @Override
    public ApprovalMode currentMode() {
        return this.modeRef.get();
    }

    @Override
    public void setMode(ApprovalMode mode) {
        if (mode != null) {
            this.modeRef.set(mode);
        }
    }

    @Override
    public void allowForSession(String toolName) {
        if (toolName != null && !toolName.isBlank()) {
            this.sessionAllowedTools.add(toolName);
        }
    }

    @Override
    public void resetSessionAllowlist() {
        this.sessionAllowedTools.clear();
    }

    @Override
    public Set<String> sessionAllowlist() {
        return Set.copyOf(this.sessionAllowedTools);
    }
}
