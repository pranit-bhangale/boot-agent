package com.boot.agent.hitl.internal;

import com.boot.agent.hitl.api.HitlConversationContext;
import com.boot.agent.hitl.api.HitlProperties;
import com.boot.agent.hitl.api.HitlProperties.ApprovalMode;
import com.boot.agent.hitl.api.ToolApprovalPolicy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * PostgreSQL-backed HITL approval policy persisting global approval mode and per-conversation
 * tool allowlists across pods, with optional Redis read-through caching for global mode.
 */
@Slf4j
@Component
@EnableConfigurationProperties(HitlProperties.class)
class DefaultToolApprovalPolicy implements ToolApprovalPolicy {

    private static final String DEFAULT_POLICY_KEY = "default";
    private static final String MODE_REDIS_KEY = "boot:ai:hitl:mode";
    private static final Duration MODE_CACHE_TTL = Duration.ofMinutes(5);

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
    private final StringRedisTemplate redisTemplate;

    DefaultToolApprovalPolicy(
            HitlProperties properties,
            JdbcTemplate jdbcTemplate,
            ObjectProvider<StringRedisTemplate> redisTemplateProvider
    ) {
        this.properties = properties;
        this.jdbcTemplate = jdbcTemplate;
        this.redisTemplate = properties.redisPubsubEnabled() ? redisTemplateProvider.getIfAvailable() : null;
    }

    @Override
    public boolean requiresApproval(String toolName, boolean readOnlyHint) {
        return requiresApproval(HitlConversationContext.current(), toolName, readOnlyHint);
    }

    @Override
    public boolean requiresApproval(String conversationId, String toolName, boolean readOnlyHint) {
        if (toolName == null || toolName.isBlank()) return true;
        String normalizedTool = toolName.trim();
        if (this.properties.exemptInternalTools().contains(normalizedTool)) return false;
        String convId = normalizeConversationId(conversationId);
        Integer count = this.jdbcTemplate.queryForObject(CHECK_ALLOWLIST_SQL, Integer.class, convId, normalizedTool);
        if (count != null && count > 0) return false;
        ApprovalMode current = currentMode();
        if (current != ApprovalMode.RISK_BASED) {
            return true;
        }
        return !readOnlyHint && !this.properties.autoApprovedReadOnlyTools().contains(normalizedTool);
    }

    @Override
    public ApprovalMode currentMode() {
        if (this.redisTemplate != null) {
            try {
                String cached = this.redisTemplate.opsForValue().get(MODE_REDIS_KEY);
                if (cached != null && !cached.isBlank()) {
                    return ApprovalMode.valueOf(cached);
                }
            } catch (Exception ex) {
                log.debug("[HITL] Redis mode lookup skipped: {}", ex.getMessage());
            }
        }
        List<String> modes = this.jdbcTemplate.queryForList(SELECT_MODE_SQL, String.class, DEFAULT_POLICY_KEY);
        ApprovalMode resolved = (modes.isEmpty() || modes.getFirst() == null || modes.getFirst().isBlank())
                ? this.properties.mode()
                : ApprovalMode.valueOf(modes.getFirst());
        cacheModeInRedis(resolved);
        return resolved;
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
        cacheModeInRedis(mode);
    }

    @Override
    public void allowForSession(String toolName) {
        allowForSession(HitlConversationContext.current(), toolName);
    }

    @Override
    public void allowForSession(String conversationId, String toolName) {
        if (toolName == null || toolName.isBlank()) return;
        String convId = normalizeConversationId(conversationId);
        try {
            this.jdbcTemplate.update(INSERT_ALLOWLIST_SQL, convId, toolName.trim());
        } catch (DuplicateKeyException ignored) {
            // Already allowlisted for this conversation.
        }
    }

    @Override
    public void resetSessionAllowlist() {
        resetSessionAllowlist(HitlConversationContext.current());
    }

    @Override
    public void resetSessionAllowlist(String conversationId) {
        this.jdbcTemplate.update(DELETE_ALLOWLIST_SQL, normalizeConversationId(conversationId));
    }

    @Override
    public Set<String> sessionAllowlist() {
        return sessionAllowlist(HitlConversationContext.current());
    }

    @Override
    public Set<String> sessionAllowlist(String conversationId) {
        return new LinkedHashSet<>(this.jdbcTemplate.queryForList(
                SELECT_ALLOWLIST_SQL, String.class, normalizeConversationId(conversationId)
        ));
    }

    private void cacheModeInRedis(ApprovalMode mode) {
        if (this.redisTemplate == null || mode == null) return;
        try {
            this.redisTemplate.opsForValue().set(MODE_REDIS_KEY, mode.name(), MODE_CACHE_TTL);
        } catch (Exception ex) {
            log.debug("[HITL] Redis mode cache update skipped: {}", ex.getMessage());
        }
    }

    private static String normalizeConversationId(String conversationId) {
        return (conversationId == null || conversationId.isBlank())
                ? HitlConversationContext.current()
                : conversationId.trim();
    }
}
