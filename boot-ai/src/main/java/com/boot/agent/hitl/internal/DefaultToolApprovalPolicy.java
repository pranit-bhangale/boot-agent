package com.boot.agent.hitl.internal;

import com.boot.agent.hitl.api.HitlConversationContext;
import com.boot.agent.hitl.api.HitlProperties;
import com.boot.agent.hitl.api.HitlProperties.ApprovalMode;
import com.boot.agent.hitl.api.ToolApprovalPolicy;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Thread-safe HITL approval policy supporting strict prompting, risk-based auto-approval
 * for explicitly trusted read-only tools, and per-conversation {@link AtomicReference} allowlists.
 */
@Component
@EnableConfigurationProperties(HitlProperties.class)
class DefaultToolApprovalPolicy implements ToolApprovalPolicy {

    private static final int MAX_TRACKED_CONVERSATIONS = 1000;

    private final HitlProperties properties;
    private final AtomicReference<ApprovalMode> modeRef;
    private final AtomicReference<Map<String, Set<String>>> conversationAllowlists =
            new AtomicReference<>(Map.of());

    DefaultToolApprovalPolicy(HitlProperties properties) {
        this.properties = properties;
        this.modeRef = new AtomicReference<>(properties.mode());
    }

    @Override
    public boolean requiresApproval(String toolName, boolean readOnlyHint) {
        if (toolName == null || toolName.isBlank()) return true;
        if (this.properties.exemptInternalTools().contains(toolName)) return false;
        String convId = HitlConversationContext.current();
        if (this.conversationAllowlists.get().getOrDefault(convId, Set.of()).contains(toolName)) return false;
        ApprovalMode current = this.modeRef.get();
        return current != ApprovalMode.RISK_BASED || !readOnlyHint || !this.properties.autoApprovedReadOnlyTools().contains(toolName);
    }

    @Override
    public ApprovalMode currentMode() {
        return this.modeRef.get();
    }

    @Override
    public void setMode(ApprovalMode mode) {
        if (mode != null) this.modeRef.set(mode);
    }

    @Override
    public void allowForSession(String toolName) {
        if (toolName == null || toolName.isBlank()) return;
        String trimmed = toolName.trim();
        String convId = HitlConversationContext.current();
        this.conversationAllowlists.updateAndGet(current -> {
            LinkedHashMap<String, Set<String>> next = new LinkedHashMap<>(current.size() + 1, 0.75f, true);
            next.putAll(current);
            Set<String> existing = next.getOrDefault(convId, Set.of());
            if (existing.contains(trimmed)) return current;
            Set<String> updatedTools = new LinkedHashSet<>(existing);
            updatedTools.add(trimmed);
            next.put(convId, Collections.unmodifiableSet(updatedTools));
            while (next.size() > MAX_TRACKED_CONVERSATIONS) {
                var it = next.entrySet().iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                } else {
                    break;
                }
            }
            return Collections.unmodifiableMap(next);
        });
    }

    @Override
    public void resetSessionAllowlist() {
        String convId = HitlConversationContext.current();
        this.conversationAllowlists.updateAndGet(current -> {
            if (!current.containsKey(convId)) return current;
            LinkedHashMap<String, Set<String>> next = new LinkedHashMap<>(current);
            next.remove(convId);
            return Collections.unmodifiableMap(next);
        });
    }

    @Override
    public Set<String> sessionAllowlist() {
        return this.conversationAllowlists.get().getOrDefault(HitlConversationContext.current(), Set.of());
    }
}
