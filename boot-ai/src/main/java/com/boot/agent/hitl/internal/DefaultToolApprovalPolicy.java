package com.boot.agent.hitl.internal;

import com.boot.agent.hitl.api.HitlConversationContext;
import com.boot.agent.hitl.api.HitlProperties;
import com.boot.agent.hitl.api.HitlProperties.ApprovalMode;
import com.boot.agent.hitl.api.ToolApprovalPolicy;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * PostgreSQL-backed HITL approval policy persisting global approval mode and per-conversation
 * tool allowlists across pods so operator decisions remain consistent under horizontal scaling.
 */
@Component
@EnableConfigurationProperties(HitlProperties.class)
class DefaultToolApprovalPolicy implements ToolApprovalPolicy {

    private static final String DEFAULT_POLICY_KEY = "default";

    private static final String SELECT_MODE_SQL = """
            SELECT approval_mode FROM hitl_policy_state WHERE policy_key = ?
            """;

    private static final String UPDATE_MODE_SQL = """
            UPDATE hitl_policy_state
            SET approval_mode = ?, updated_at = CURRENT_TIMESTAMP
            WHERE policy_key = ?
            """;

    private static final String INSERT_MODE_SQL = """
            INSERT INTO hitl_policy_state (policy_key, approval_mode, updated_at)
            VALUES (?, ?, CURRENT_TIMESTAMP)
            """;

    private static final String CHECK_ALLOWLIST_SQL = """
            SELECT COUNT(*) FROM hitl_conversation_allowlists
            WHERE conversation_id = ? AND tool_name = ?
            """;

    private static final String INSERT_ALLOWLIST_SQL = """
            INSERT INTO hitl_conversation_allowlists (conversation_id, tool_name, granted_at)
            VALUES (?, ?, CURRENT_TIMESTAMP)
            """;

    private static final String DELETE_ALLOWLIST_SQL = """
            DELETE FROM hitl_conversation_allowlists WHERE conversation_id = ?
            """;

    private static final String SELECT_ALLOWLIST_SQL = """
            SELECT tool_name FROM hitl_conversation_allowlists
            WHERE conversation_id = ?
            ORDER BY granted_at ASC, tool_name ASC
            """;

    private final HitlProperties properties;
    private final JdbcTemplate jdbcTemplate;

    DefaultToolApprovalPolicy(HitlProperties properties, JdbcTemplate jdbcTemplate) {
        this.properties = properties;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public boolean requiresApproval(String toolName, boolean readOnlyHint) {
        if (toolName == null || toolName.isBlank()) return true;
        if (this.properties.exemptInternalTools().contains(toolName)) return false;
        String convId = HitlConversationContext.current();
        Integer count = this.jdbcTemplate.queryForObject(CHECK_ALLOWLIST_SQL, Integer.class, convId, toolName);
        if (count != null && count > 0) return false;
        ApprovalMode current = currentMode();
        return current != ApprovalMode.RISK_BASED
                || !readOnlyHint
                || !this.properties.autoApprovedReadOnlyTools().contains(toolName);
    }

    @Override
    public ApprovalMode currentMode() {
        List<String> modes = this.jdbcTemplate.queryForList(SELECT_MODE_SQL, String.class, DEFAULT_POLICY_KEY);
        if (modes.isEmpty() || modes.getFirst() == null || modes.getFirst().isBlank()) {
            return this.properties.mode();
        }
        return ApprovalMode.valueOf(modes.getFirst());
    }

    @Override
    public void setMode(ApprovalMode mode) {
        if (mode == null) return;
        int updated = this.jdbcTemplate.update(UPDATE_MODE_SQL, mode.name(), DEFAULT_POLICY_KEY);
        if (updated == 0) {
            try {
                this.jdbcTemplate.update(INSERT_MODE_SQL, DEFAULT_POLICY_KEY, mode.name());
            } catch (DuplicateKeyException ignored) {
                this.jdbcTemplate.update(UPDATE_MODE_SQL, mode.name(), DEFAULT_POLICY_KEY);
            }
        }
    }

    @Override
    public void allowForSession(String toolName) {
        if (toolName == null || toolName.isBlank()) return;
        String convId = HitlConversationContext.current();
        try {
            this.jdbcTemplate.update(INSERT_ALLOWLIST_SQL, convId, toolName.trim());
        } catch (DuplicateKeyException ignored) {
            // Already allowlisted for this conversation.
        }
    }

    @Override
    public void resetSessionAllowlist() {
        this.jdbcTemplate.update(DELETE_ALLOWLIST_SQL, HitlConversationContext.current());
    }

    @Override
    public Set<String> sessionAllowlist() {
        return new LinkedHashSet<>(this.jdbcTemplate.queryForList(
                SELECT_ALLOWLIST_SQL, String.class, HitlConversationContext.current()
        ));
    }
}
